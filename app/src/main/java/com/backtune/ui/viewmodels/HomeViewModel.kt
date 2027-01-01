package com.backtune.ui.viewmodels

import android.content.Context
import com.backtune.R
import com.backtune.data.PlaylistImporter
import dagger.hilt.android.qualifiers.ApplicationContext

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.core.AppError
import com.backtune.core.AppErrorKind
import com.backtune.core.AppResult
import com.backtune.data.AppSettingsManager
import com.backtune.data.PlaylistRepository
import com.backtune.data.TrackRepository
import com.backtune.data.model.DownloadStatus
import com.backtune.data.model.TrackEntity
import com.backtune.download.MediaDownloadManager
import com.backtune.extraction.AudioStreamInfo
import com.backtune.extraction.ExtractedAudio
import com.backtune.extraction.ExtractedMedia
import com.backtune.extraction.Platform
import com.backtune.extraction.StreamExtractor
import com.backtune.extraction.StreamUrlValidator
import com.backtune.extraction.UrlNormalizer
import com.backtune.extraction.VideoStreamInfo
import com.backtune.player.SimpleTrack
import com.backtune.ui.theme.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.backtune.player.StreamResolver
import com.backtune.data.RecommendationRepository
import com.backtune.data.db.TrackDao
import com.backtune.data.model.FeedItemEntity
import com.backtune.data.subscriptions.SubscriptionRepository
import com.backtune.extraction.SearchResultItem
import javax.inject.Inject

enum class TrackFilter {
    ALL,
    FAVORITES,
    YOUTUBE,
    FACEBOOK,
}

data class ClipboardCandidate(
    val url: String,
    val platform: Platform,
)

data class HomeUiState(
    val input: String = "",
    val isExtracting: Boolean = false,
    val busyTrackId: String? = null,
    val error: AppError? = null,
)

/** What a pasted or shared link points at, shown before the user taps Play. */
sealed interface LinkPreview {
    val url: String

    data class Loading(override val url: String, val platform: Platform) : LinkPreview
    data class Ready(
        override val url: String,
        val platform: Platform,
        val title: String,
        val author: String,
        val thumbnailUrl: String?,
        val durationMs: Long,
        val isPlaylist: Boolean,
    ) : LinkPreview
    data class Failed(override val url: String) : LinkPreview
}

/** Replace the whole queue, e.g. with a freshly imported playlist. */
data class QueueRequest(val tracks: List<SimpleTrack>, val startIndex: Int)

sealed interface PlayRequest {
    val track: SimpleTrack

    data class PlayNow(override val track: SimpleTrack) : PlayRequest
    data class PlayNext(override val track: SimpleTrack) : PlayRequest
    data class AddToQueue(override val track: SimpleTrack) : PlayRequest
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val extractor: StreamExtractor,
    private val playlistImporter: PlaylistImporter,
    private val repository: TrackRepository,
    private val playlistRepository: PlaylistRepository,
    private val downloadManager: MediaDownloadManager,
    private val settingsManager: AppSettingsManager,
    private val streamResolver: StreamResolver,
    private val recommendations: RecommendationRepository,
    subscriptionRepository: SubscriptionRepository,
    trackDao: TrackDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _infoMessage = MutableStateFlow<String?>(null)
    val infoMessage: StateFlow<String?> = _infoMessage.asStateFlow()

    private val _playRequest = MutableStateFlow<PlayRequest?>(null)
    val playRequest: StateFlow<PlayRequest?> = _playRequest.asStateFlow()

    val continueListening: StateFlow<List<TrackEntity>> = trackDao.observeContinueListening()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val newFromSubscriptions: StateFlow<List<FeedItemEntity>> = subscriptionRepository.observeFeed()
        .map { it.take(12) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** First picks for the Home shelf; "See all" shows the endless list. */
    val forYou: StateFlow<List<SearchResultItem>> = recommendations.items
        .map { it.take(FOR_YOU_SHELF_SIZE) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _forYouLoading = MutableStateFlow(false)
    val forYouLoading: StateFlow<Boolean> = _forYouLoading.asStateFlow()

    /** Builds "For you" from recent plays; cached for an hour. */
    fun loadForYou(force: Boolean = false) {
        if (_forYouLoading.value) return
        _forYouLoading.value = true
        viewModelScope.launch {
            runCatching { recommendations.refresh(force) }
            _forYouLoading.value = false
        }
    }

    private val _linkPreview = MutableStateFlow<LinkPreview?>(null)
    val linkPreview: StateFlow<LinkPreview?> = _linkPreview.asStateFlow()
    private var previewJob: Job? = null

    private val _queueRequest = MutableStateFlow<QueueRequest?>(null)
    val queueRequest: StateFlow<QueueRequest?> = _queueRequest.asStateFlow()

    private val _downloadTarget = MutableStateFlow<ExtractedMedia?>(null)
    val downloadTarget: StateFlow<ExtractedMedia?> = _downloadTarget.asStateFlow()

    private val _filter = MutableStateFlow(TrackFilter.ALL)
    val filter: StateFlow<TrackFilter> = _filter.asStateFlow()

    private val _clipboardCandidate = MutableStateFlow<ClipboardCandidate?>(null)
    val clipboardCandidate: StateFlow<ClipboardCandidate?> = _clipboardCandidate.asStateFlow()

    private var dismissedClipboardUrl: String? = null

    /** Links pasted, shared in or played this session; never offered again. */
    private val usedLinks = mutableSetOf<String>()
    private var clipboardCheckJob: Job? = null

    val themeMode: StateFlow<ThemeMode> = settingsManager.settings
        .map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settingsManager.settings.value.themeMode)

    val autoCheckClipboard: StateFlow<Boolean> = settingsManager.settings
        .map { it.autoCheckClipboard }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settingsManager.settings.value.autoCheckClipboard)

    val allTracks: StateFlow<List<TrackEntity>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredTracks: StateFlow<List<TrackEntity>> = combine(allTracks, _filter) { tracks, f ->
        when (f) {
            TrackFilter.ALL -> tracks
            TrackFilter.FAVORITES -> tracks.filter { it.saved }
            TrackFilter.YOUTUBE -> tracks.filter { UrlNormalizer.detectPlatform(it.sourceUrl) == Platform.YOUTUBE }
            TrackFilter.FACEBOOK -> tracks.filter { UrlNormalizer.detectPlatform(it.sourceUrl) == Platform.FACEBOOK }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeDownloadCount: StateFlow<Int> = downloadManager.observeDownloads()
        .map { list ->
            list.count {
                it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.MUXING
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val completedFormatsByUrl: StateFlow<Map<String, Set<String>>> =
        downloadManager.observeCompletedFormatsByUrl()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun cycleThemeMode() = settingsManager.cycleThemeMode()

    fun setFilter(filter: TrackFilter) {
        _filter.value = filter
    }

    /**
     * Offers the clipboard link as a "Tap to Play" banner, but only when the
     * input box is empty and the link is new: not dismissed, not pasted or
     * played already in this session, and not in the play history.
     */
    fun checkClipboard(rawText: String?) {
        clipboardCheckJob?.cancel()
        val url = rawText?.let(UrlNormalizer::normalize)
        val platform = url?.let(UrlNormalizer::detectPlatform) ?: Platform.UNKNOWN
        if (url == null || platform == Platform.UNKNOWN ||
            url == dismissedClipboardUrl ||
            url in usedLinks ||
            _uiState.value.input.isNotBlank()
        ) {
            _clipboardCandidate.value = null
            return
        }
        clipboardCheckJob = viewModelScope.launch {
            val alreadyPlayed = repository.getById(url)?.let { it.lastPlayedAt > 0 } == true ||
                allTracks.value.any { it.sourceUrl == url }
            _clipboardCandidate.value = if (alreadyPlayed) {
                usedLinks += url
                null
            } else {
                ClipboardCandidate(url = url, platform = platform)
            }
        }
    }

    /** Remembers a link the user has pasted or played, and drops its banner. */
    private fun markLinkUsed(url: String) {
        usedLinks += url
        if (_clipboardCandidate.value?.url == url || _uiState.value.input.isNotBlank()) {
            clipboardCheckJob?.cancel()
            _clipboardCandidate.value = null
        }
    }

    fun dismissClipboard() {
        dismissedClipboardUrl = _clipboardCandidate.value?.url
        _clipboardCandidate.value = null
    }

    fun applyClipboardAndPlay() {
        val candidate = _clipboardCandidate.value ?: return
        dismissedClipboardUrl = candidate.url
        _clipboardCandidate.value = null
        _uiState.value = _uiState.value.copy(input = candidate.url, error = null)
        submit()
    }

    fun onInputChange(text: String) {
        _uiState.value = _uiState.value.copy(input = text, error = null)
        UrlNormalizer.normalize(text)?.let(::markLinkUsed)
        updatePreview(text)
    }

    fun prefill(url: String) {
        _uiState.value = _uiState.value.copy(input = url, error = null)
        UrlNormalizer.normalize(url)?.let(::markLinkUsed)
        updatePreview(url)
    }

    private fun clearInput() {
        previewJob?.cancel()
        _linkPreview.value = null
        clearInput()
    }

    /**
     * Fetches title and thumbnail for a supported link. It goes through the
     * shared StreamResolver cache, so tapping Play afterwards starts at once.
     */
    private fun updatePreview(input: String) {
        val url = UrlNormalizer.normalize(input)
        val platform = url?.let(UrlNormalizer::detectPlatform) ?: Platform.UNKNOWN
        if (url == null || platform == Platform.UNKNOWN) {
            previewJob?.cancel()
            _linkPreview.value = null
            return
        }
        val current = _linkPreview.value
        if (current != null && current.url == url && current !is LinkPreview.Failed) return
        previewJob?.cancel()
        _linkPreview.value = LinkPreview.Loading(url, platform)
        previewJob = viewModelScope.launch {
            delay(PREVIEW_DEBOUNCE_MS)
            val isPlaylist = UrlNormalizer.isYouTubePlaylistUrl(url)
            // For a playlist, preview the video it points at; NewPipe needs a
            // full extraction for playlist details, which is too slow here.
            val videoUrl = if (isPlaylist) {
                UrlNormalizer.videoIdOf(url)?.let { "https://www.youtube.com/watch?v=$it" }
            } else {
                url
            }
            if (videoUrl == null) {
                _linkPreview.value = LinkPreview.Ready(
                    url = url,
                    platform = platform,
                    title = context.getString(R.string.preview_youtube_playlist),
                    author = "",
                    thumbnailUrl = null,
                    durationMs = 0L,
                    isPlaylist = true,
                )
                return@launch
            }
            _linkPreview.value = when (val res = streamResolver.getMedia(videoUrl)) {
                is AppResult.Success -> LinkPreview.Ready(
                    url = url,
                    platform = platform,
                    title = res.value.title,
                    author = res.value.author,
                    thumbnailUrl = res.value.thumbnailUrl,
                    durationMs = res.value.durationMs,
                    isPlaylist = isPlaylist,
                )
                is AppResult.Failure -> LinkPreview.Failed(url)
            }
        }
    }

    fun submit() {
        val state = _uiState.value
        if (state.isExtracting) return
        val url = UrlNormalizer.normalize(state.input)
        if (url == null) {
            _uiState.value = state.copy(error = AppError(AppErrorKind.UNSUPPORTED_URL))
            return
        }
        markLinkUsed(url)
        if (UrlNormalizer.isYouTubePlaylistUrl(url)) {
            importPlaylistUrl(url)
            return
        }
        if (UrlNormalizer.detectPlatform(url) == Platform.UNKNOWN) {
            _uiState.value = state.copy(error = AppError(AppErrorKind.UNSUPPORTED_URL))
            return
        }
        _uiState.value = state.copy(isExtracting = true, error = null)
        viewModelScope.launch {
            when (val result = streamResolver.getMedia(url)) {
                is AppResult.Success -> onExtracted(result.value.toExtractedAudio())
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    isExtracting = false,
                    error = result.error,
                )
            }
        }
    }

    /** Imports a playlist link and starts playing it right away (from `v=` if given). */
    private fun importPlaylistUrl(url: String) {
        _uiState.value = _uiState.value.copy(isExtracting = true, error = null)
        viewModelScope.launch {
            when (val result = playlistImporter.import(url)) {
                is AppResult.Success -> {
                    val imported = result.value
                    clearInput()
                    _infoMessage.value = context.getString(
                        R.string.playlist_imported, imported.tracks.size, imported.title,
                    )
                    _queueRequest.value = QueueRequest(imported.tracks, imported.startIndex)
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    isExtracting = false,
                    error = result.error,
                )
            }
        }
    }

    fun onQueueRequestConsumed() {
        _queueRequest.value = null
    }

    fun clearInfoMessage() {
        _infoMessage.value = null
    }

    private suspend fun onExtracted(audio: ExtractedAudio) {
        val track = repository.run { audio.toBestTrack() }
        repository.recordPlay(track)
        _uiState.value = HomeUiState(input = "")
        _playRequest.value = PlayRequest.PlayNow(track)
    }

    fun playTrack(entity: TrackEntity) {
        resolveAndDispatch(entity, DispatchMode.PLAY_NOW)
    }

    fun playNextTrack(entity: TrackEntity) {
        resolveAndDispatch(entity, DispatchMode.PLAY_NEXT)
    }

    fun queueTrack(entity: TrackEntity) {
        resolveAndDispatch(entity, DispatchMode.ADD_TO_QUEUE)
    }

    private enum class DispatchMode { PLAY_NOW, PLAY_NEXT, ADD_TO_QUEUE }

    private fun resolveAndDispatch(entity: TrackEntity, mode: DispatchMode) {
        if (_uiState.value.busyTrackId != null) return
        viewModelScope.launch {
            val needsRefresh = StreamUrlValidator.isExpiredOrStale(
                streamUrl = entity.streamUrl,
                lastPlayedAtMs = entity.lastPlayedAt,
            )
            val resolvedTrack = if (!needsRefresh) {
                repository.run { entity.toSimpleTrack() }
            } else {
                _uiState.value = _uiState.value.copy(busyTrackId = entity.id, error = null)
                when (val result = extractor.extract(entity.sourceUrl)) {
                    is AppResult.Success -> {
                        val fresh = repository.run { result.value.toBestTrack() }
                            .copy(resumePositionMs = entity.resumePositionMs)
                        _uiState.value = _uiState.value.copy(busyTrackId = null)
                        fresh
                    }
                    is AppResult.Failure -> {
                        _uiState.value = _uiState.value.copy(
                            busyTrackId = null,
                            error = result.error,
                        )
                        return@launch
                    }
                }
            }
            if (mode == DispatchMode.PLAY_NOW) {
                repository.recordPlay(resolvedTrack)
            }
            _playRequest.value = when (mode) {
                DispatchMode.PLAY_NOW -> PlayRequest.PlayNow(resolvedTrack)
                DispatchMode.PLAY_NEXT -> PlayRequest.PlayNext(resolvedTrack)
                DispatchMode.ADD_TO_QUEUE -> PlayRequest.AddToQueue(resolvedTrack)
            }
        }
    }

    fun onPlayRequestConsumed() {
        _playRequest.value = null
    }

    fun toggleSaved(entity: TrackEntity) {
        viewModelScope.launch { repository.setSaved(entity.id, !entity.saved) }
    }

    fun delete(entity: TrackEntity) {
        viewModelScope.launch { repository.delete(entity.id) }
    }

    /** Puts back a row removed by swipe, for the snackbar's Undo. */
    fun restore(entity: TrackEntity) {
        viewModelScope.launch { repository.restore(entity) }
    }

    fun downloadFromInput() {
        val state = _uiState.value
        if (state.isExtracting) return
        val url = UrlNormalizer.normalize(state.input)
        if (url == null || UrlNormalizer.detectPlatform(url) == Platform.UNKNOWN) {
            _uiState.value = state.copy(error = AppError(AppErrorKind.UNSUPPORTED_URL))
            return
        }
        _uiState.value = state.copy(isExtracting = true, error = null)
        viewModelScope.launch {
            when (val result = streamResolver.getMedia(url)) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(isExtracting = false)
                    if (result.value.isLive) _infoMessage.value = context.getString(R.string.live_no_download)
                    else _downloadTarget.value = result.value
                }
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    isExtracting = false,
                    error = result.error,
                )
            }
        }
    }

    fun requestDownloadForTrack(entity: TrackEntity) {
        if (_uiState.value.busyTrackId != null) return
        _uiState.value = _uiState.value.copy(busyTrackId = entity.id, error = null)
        viewModelScope.launch {
            when (val result = extractor.extractMedia(entity.sourceUrl)) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(busyTrackId = null)
                    _downloadTarget.value = result.value
                }
                is AppResult.Failure -> {
                    _uiState.value = _uiState.value.copy(
                        busyTrackId = null,
                        error = result.error,
                    )
                }
            }
        }
    }

    fun startAudioDownload(media: ExtractedMedia, stream: AudioStreamInfo) {
        downloadManager.enqueueAudio(media, stream)
        _downloadTarget.value = null
    }

    fun startVideoDownload(media: ExtractedMedia, videoStream: VideoStreamInfo) {
        val companionAudio = media.audioStreams
            .firstOrNull { it.mimeType.contains("mp4", ignoreCase = true) }
            ?: media.audioStreams.firstOrNull()
        downloadManager.enqueueVideo(media, videoStream, companionAudio)
        _downloadTarget.value = null
    }

    fun dismissDownloadOptions() {
        _downloadTarget.value = null
    }
}

private const val PREVIEW_DEBOUNCE_MS = 350L
private const val FOR_YOU_SHELF_SIZE = 15
