package com.backtune.ui.viewmodels

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.backtune.player.ChannelSpeeds
import com.backtune.player.CastState
import com.backtune.player.CastManager
import com.backtune.player.CastDevice
import com.backtune.player.AbSection
import com.backtune.player.AbRepeat
import com.backtune.data.model.BookmarkEntity
import com.backtune.data.db.ExtrasDao
import android.widget.Toast
import com.backtune.R
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.backtune.core.AppResult
import com.backtune.core.NetworkConstants
import com.backtune.data.AppSettingsManager
import com.backtune.data.TrackRepository
import com.backtune.download.MediaDownloadManager
import com.backtune.extraction.AudioStreamInfo
import com.backtune.extraction.ExtractedMedia
import com.backtune.extraction.StreamExtractor
import com.backtune.extraction.VideoChapter
import com.backtune.extraction.VideoStreamInfo
import com.backtune.player.ActivePlayerHolder
import com.backtune.player.AudioEnhancementManager
import com.backtune.player.EqPreset
import com.backtune.player.EqualizerManager
import com.backtune.player.EqualizerUiState
import com.backtune.player.MediaItemConverter
import com.backtune.player.StreamResolver
import com.backtune.player.Lyrics
import com.backtune.player.LyricsRepository
import com.backtune.player.PlayerLogic
import com.backtune.player.SimpleTrack
import com.backtune.player.SleepTimerManager
import com.backtune.player.SleepTimerState
import com.backtune.service.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

data class QueueItemUi(
    val index: Int,
    val mediaId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val isCurrent: Boolean,
    /** Original web link of this queue item, for Copy link / Share link. */
    val sourceUrl: String? = null,
)

data class PlaybackUiState(
    val currentMediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUrl: String? = null,
    val sourceUrl: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val hasMedia: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val skipIntervalSeconds: Int = 10,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleEnabled: Boolean = false,
    val queue: List<QueueItemUi> = emptyList(),
    val currentQueueIndex: Int = 0,
    val isRecoveringStream: Boolean = false,
    val playbackError: String? = null,
    val isLive: Boolean = false,
    val isVideoMode: Boolean = false,
    val isSwitchingVideoMode: Boolean = false,
    val selectedVideoHeight: Int? = null,
    val availableVideoQualities: List<VideoStreamInfo> = emptyList(),
    val chapters: List<VideoChapter> = emptyList(),
    val currentChapterTitle: String? = null,
)

sealed interface LyricsUi {
    data object Idle : LyricsUi
    data object Loading : LyricsUi
    data class Ready(val lyrics: Lyrics) : LyricsUi
    data object Error : LyricsUi
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val extractor: StreamExtractor,
    private val streamResolver: StreamResolver,
    private val lyricsRepository: LyricsRepository,
    private val repository: TrackRepository,
    private val sleepTimerManager: SleepTimerManager,
    private val audioEnhancementManager: AudioEnhancementManager,
    private val equalizerManager: EqualizerManager,
    private val downloadManager: MediaDownloadManager,
    private val settingsManager: AppSettingsManager,
    private val abRepeat: AbRepeat,
    private val channelSpeeds: ChannelSpeeds,
    private val castManager: CastManager,
    private val extrasDao: ExtrasDao,
    private val alarmClock: com.backtune.alarm.AlarmClock,
    private val activePlayerHolder: ActivePlayerHolder,
) : ViewModel() {

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    val hasMedia: StateFlow<Boolean> = _state
        .map { it.hasMedia }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val currentMediaId: StateFlow<String?> = _state
        .map { it.currentMediaId }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val liveExoPlayer: StateFlow<ExoPlayer?> = activePlayerHolder.player

    private val _downloadTarget = MutableStateFlow<ExtractedMedia?>(null)
    val downloadTarget: StateFlow<ExtractedMedia?> = _downloadTarget.asStateFlow()

    private val _isLoadingDownloadOptions = MutableStateFlow(false)
    val isLoadingDownloadOptions: StateFlow<Boolean> = _isLoadingDownloadOptions.asStateFlow()

    val completedFormatsByUrl: StateFlow<Map<String, Set<String>>> =
        downloadManager.observeCompletedFormatsByUrl()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Channel page of the current track, once its details are known. */
    private val _channelUrl = MutableStateFlow<String?>(null)
    val channelUrl: StateFlow<String?> = _channelUrl.asStateFlow()

    private val _lyrics = MutableStateFlow<LyricsUi>(LyricsUi.Idle)
    val lyrics: StateFlow<LyricsUi> = _lyrics.asStateFlow()
    private var lyricsForId: String? = null

    val normalizeVolume: StateFlow<Boolean> = settingsManager.settings
        .map { it.normalizeVolume }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settingsManager.settings.value.normalizeVolume)

    fun toggleNormalizeVolume() {
        settingsManager.setNormalizeVolume(!settingsManager.settings.value.normalizeVolume)
    }

    /** Loads lyrics for the current track once; the view calls it when opened. */
    fun loadLyrics(force: Boolean = false) {
        val st = _state.value
        val id = st.currentMediaId ?: return
        if (!force && lyricsForId == id && _lyrics.value !is LyricsUi.Error) return
        lyricsForId = id
        _lyrics.value = LyricsUi.Loading
        viewModelScope.launch {
            val found = lyricsRepository.find(st.title, st.artist, st.durationMs)
            if (lyricsForId == id) {
                _lyrics.value = if (found == null) LyricsUi.Error else LyricsUi.Ready(found)
            }
        }
    }

    // ---- A-B repeat, bookmarks, channel speed, cast ----

    val abSection: StateFlow<AbSection?> = abRepeat.section

    fun markAbPoint() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId ?: return
        if (!c.isCurrentMediaItemLive) abRepeat.mark(id, c.currentPosition.coerceAtLeast(0L))
    }

    fun clearAb() = abRepeat.clear()

    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    val bookmarks: StateFlow<List<BookmarkEntity>> = currentMediaId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else extrasDao.observeBookmarksFor(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addBookmark(note: String, positionMs: Long) {
        val track = currentTrack() ?: return
        viewModelScope.launch {
            extrasDao.upsertBookmark(
                BookmarkEntity(
                    trackId = track.id,
                    title = track.title,
                    author = track.author,
                    thumbnailUrl = track.thumbnailUrl,
                    sourceUrl = track.sourceUrl,
                    positionMs = positionMs,
                    note = note.trim(),
                )
            )
        }
    }

    fun updateBookmark(bookmark: BookmarkEntity, note: String) {
        viewModelScope.launch { extrasDao.upsertBookmark(bookmark.copy(note = note.trim())) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { extrasDao.deleteBookmark(id) }
    }

    /** Makes the current song the alarm sound; time and days are set on the alarm screen. */
    fun useAsAlarm() {
        currentTrack()?.let { alarmClock.update(alarmClock.config.value.copy(track = it)) }
    }

    /**
     * The current queue item as a track. Read from the player itself: the
     * controller's copy leaves out where the audio comes from.
     */
    fun currentTrack(): SimpleTrack? =
        activePlayerHolder.player.value?.currentMediaItem?.let(MediaItemConverter::toSimpleTrack)

    /** Channels with a remembered speed, by normalised name. */
    val rememberedSpeeds: StateFlow<Map<String, Float>> = channelSpeeds.speeds

    fun setRememberSpeed(author: String, remember: Boolean) {
        viewModelScope.launch {
            if (remember) channelSpeeds.remember(author, _state.value.playbackSpeed) else channelSpeeds.forget(author)
        }
    }

    val castState: StateFlow<CastState> = castManager.state
    val castDevices: StateFlow<List<CastDevice>> = castManager.devices
    val castSupported: Boolean get() = castManager.isSupported
    fun startCastDiscovery() = castManager.startDiscovery()
    fun stopCastDiscovery() = castManager.stopDiscovery()
    fun connectCast(id: String) = castManager.connect(id)
    fun disconnectCast() = castManager.disconnect()

    val sleepTimerState: StateFlow<SleepTimerState> = sleepTimerManager.state
    val skipSilenceEnabled: StateFlow<Boolean> = audioEnhancementManager.skipSilence
    val volumeBoostEnabled: StateFlow<Boolean> = audioEnhancementManager.volumeBoost
    val equalizerState: StateFlow<EqualizerUiState> = equalizerManager.state

    private var recoveryAttempts = 0
    private var recoveryMediaId: String? = null
    private var activeMediaId: String? = null
    private var lastSavedPosMs: Long = 0L
    private var isVideoModeActive = false
    private var videoModeMediaId: String? = null
    private var isSwitchingMode = false
    private var activeVideoHeight: Int? = null
    private var activeVideoQualities: List<VideoStreamInfo> = emptyList()
    private var lastChaptersUrl: String? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            saveCurrentPosition(force = true)
            recoveryAttempts = 0
            recoveryMediaId = null
            if (mediaItem?.mediaId != videoModeMediaId) {
                isVideoModeActive = false
                videoModeMediaId = null
                activeVideoHeight = null
                activeVideoQualities = emptyList()
            }
            _state.value = _state.value.copy(playbackError = null)
            if (mediaItem?.mediaId != lyricsForId) {
                lyricsForId = null
                _lyrics.value = LyricsUi.Idle
            }
            activeMediaId = mediaItem?.mediaId
            lastSavedPosMs = 0L
            loadChaptersIfNeeded(mediaItem?.let(MediaItemConverter::sourceUrlOf))
            refresh()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) saveCurrentPosition(force = true)
            refresh()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                activeMediaId?.let { id ->
                    if (!id.startsWith("offline:")) {
                        viewModelScope.launch { repository.updateResumePosition(id, 0L) }
                    }
                }
            }
            refresh()
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            refresh()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            refresh()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            refresh()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            refresh()
        }

        override fun onPlayerError(error: PlaybackException) {
            // Unavailable tracks are skipped by PlaybackService; nothing to recover.
            if (error.errorCode == StreamResolver.ERROR_CODE_UNRESOLVABLE ||
                error.errorCode == StreamResolver.ERROR_CODE_WRONG_KIND
            ) return
            tryRecoverCurrentStream()
        }
    }

    init {
        connect()
        viewModelScope.launch { castManager.state.collect { refresh() } }
        viewModelScope.launch {
            var tick = 0
            while (true) {
                if (controller?.isPlaying == true) {
                    refresh()
                    tick++
                    if (tick % 10 == 0) {
                        saveCurrentPosition(force = false)
                    }
                }
                delay(500)
            }
        }
    }

    private fun connect() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(context, token).buildAsync()
        controllerFuture?.let { future ->
            viewModelScope.launch {
                val c = future.await()
                controller = c
                c.addListener(listener)
                loadChaptersIfNeeded(c.currentMediaItem?.let(MediaItemConverter::sourceUrlOf))
                refresh()
            }
        }
    }

    private fun loadChaptersIfNeeded(sourceUrl: String?) {
        if (sourceUrl.isNullOrBlank() || sourceUrl == lastChaptersUrl) return
        lastChaptersUrl = sourceUrl
        val cached = streamResolver.cached(sourceUrl)
        if (cached != null) {
            _state.value = _state.value.copy(chapters = cached.chapters)
            _channelUrl.value = cached.uploaderUrl
            return
        }
        _channelUrl.value = null
        _state.value = _state.value.copy(chapters = emptyList(), currentChapterTitle = null)
        viewModelScope.launch {
            when (val res = streamResolver.getMedia(sourceUrl)) {
                is AppResult.Success -> {
                    if (lastChaptersUrl == sourceUrl) {
                        _channelUrl.value = res.value.uploaderUrl
                        _state.value = _state.value.copy(chapters = res.value.chapters)
                        refresh()
                    }
                }
                is AppResult.Failure -> Unit
            }
        }
    }

    private fun saveCurrentPosition(force: Boolean) {
        if (!settingsManager.settings.value.rememberResumePosition) return
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId ?: activeMediaId ?: return
        if (id.isBlank() || id.startsWith("offline:")) return
        val pos = c.currentPosition.coerceAtLeast(0L)
        if (!force && kotlin.math.abs(pos - lastSavedPosMs) < 3_000L) return
        lastSavedPosMs = pos
        viewModelScope.launch {
            repository.updateResumePosition(id, pos)
        }
    }

    private fun tryRecoverCurrentStream(forceManual: Boolean = false) {
        val c = controller ?: return
        val item = c.currentMediaItem ?: return
        val mediaId = item.mediaId
        if (mediaId.isBlank()) return
        if (mediaId != recoveryMediaId) {
            recoveryMediaId = mediaId
            recoveryAttempts = 0
        }
        if (!forceManual && recoveryAttempts >= MAX_RECOVERY_ATTEMPTS) {
            _state.value = _state.value.copy(
                isRecoveringStream = false,
                playbackError = context.getString(R.string.playback_failed_retry),
            )
            return
        }
        val sourceUrl = MediaItemConverter.sourceUrlOf(item) ?: return

        recoveryAttempts++
        val resumePos = c.currentPosition.coerceAtLeast(0L)
        val index = c.currentMediaItemIndex

        _state.value = _state.value.copy(isRecoveringStream = true, playbackError = null)
        viewModelScope.launch {
            when (val result = streamResolver.getMedia(sourceUrl, forceRefresh = true)) {
                is AppResult.Success -> {
                    val fresh = repository.run { result.value.toExtractedAudio().toBestTrack() }
                    repository.updateStreamUrl(fresh.id, fresh.streamUrl, fresh.mimeType)
                    val freshItem = MediaItemConverter.toMediaItem(fresh)
                    if (index in 0 until c.mediaItemCount) {
                        isVideoModeActive = false
                        c.replaceMediaItem(index, freshItem)
                        c.seekTo(index, resumePos)
                        c.prepare()
                        c.play()
                    }
                    _state.value = _state.value.copy(isRecoveringStream = false, playbackError = null)
                }
                is AppResult.Failure -> {
                    _state.value = _state.value.copy(
                        isRecoveringStream = false,
                        playbackError = result.error.message ?: context.getString(R.string.stream_refresh_failed),
                    )
                }
            }
            refresh()
        }
    }

    fun retryRecovery() {
        tryRecoverCurrentStream(forceManual = true)
    }

    fun selectVideoQuality(stream: VideoStreamInfo) {
        setVideoMode(enabled = true, targetStream = stream)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun setVideoMode(enabled: Boolean, targetStream: VideoStreamInfo? = null) {
        if (isSwitchingMode) return
        if (targetStream == null && isVideoModeActive == enabled) return
        val exo = liveExoPlayer.value ?: return
        val c = controller ?: return
        val currentItem = c.currentMediaItem ?: return
        val sourceUrl = MediaItemConverter.sourceUrlOf(currentItem) ?: return

        isSwitchingMode = true
        _state.value = _state.value.copy(isSwitchingVideoMode = true)
        val resumePos = c.currentPosition.coerceAtLeast(0L)
        val shouldPlay = c.isPlaying || c.playWhenReady

        viewModelScope.launch {
            try {
                val cachedOrFresh = when (val res = streamResolver.getMedia(sourceUrl)) {
                    is AppResult.Success -> res.value
                    is AppResult.Failure -> null
                }
                if (cachedOrFresh == null) {
                    _state.value = _state.value.copy(
                        isSwitchingVideoMode = false,
                        playbackError = context.getString(R.string.video_load_failed),
                    )
                    isSwitchingMode = false
                    return@launch
                }

                if (cachedOrFresh.isLive) {
                    // One live playlist carries sound and picture: just allow the larger sizes.
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().apply {
                        if (enabled) clearVideoSizeConstraints() else setMaxVideoSize(426, 240)
                    }.build()
                    isVideoModeActive = enabled
                    videoModeMediaId = currentItem.mediaId.takeIf { enabled }
                    return@launch
                }

                if (enabled) {
                    val qualities = cachedOrFresh.videoStreams
                        .sortedWith(compareBy<VideoStreamInfo> { it.height }.thenBy { it.isVideoOnly })
                        .distinctBy { it.height }
                    activeVideoQualities = qualities

                    val maxPrefHeight = settingsManager.settings.value.defaultVideoQuality.maxHeight
                    val chosen = targetStream ?: run {
                        val underLimit = qualities.filter { it.height <= maxPrefHeight }
                        underLimit.maxByOrNull { it.height } ?: qualities.minByOrNull { it.height }
                    }

                    val audio = cachedOrFresh.audioStreams
                        .filter { it.mimeType.contains("mp4", ignoreCase = true) }
                        .maxByOrNull { it.bitrate }
                        ?: cachedOrFresh.audioStreams.maxByOrNull { it.bitrate }
                    val httpFactory = DefaultHttpDataSource.Factory()
                        .setUserAgent(NetworkConstants.DESKTOP_USER_AGENT)
                    val metadataItem = MediaItem.Builder()
                        .setMediaId(currentItem.mediaId)
                        .setMediaMetadata(currentItem.mediaMetadata)
                        .build()

                    if (chosen != null && !chosen.isVideoOnly) {
                        videoModeMediaId = currentItem.mediaId
                        isVideoModeActive = true
                        activeVideoHeight = chosen.height
                        val videoItem = metadataItem.buildUpon()
                            .setUri(chosen.url)
                            .setMimeType(chosen.mimeType)
                            .build()
                        val idx = c.currentMediaItemIndex.coerceAtLeast(0)
                        c.replaceMediaItem(idx, videoItem)
                        c.seekTo(idx, resumePos)
                        c.prepare()
                        if (shouldPlay) c.play()
                    } else if (chosen != null && audio != null) {
                        videoModeMediaId = currentItem.mediaId
                        isVideoModeActive = true
                        activeVideoHeight = chosen.height
                        val vSource = ProgressiveMediaSource.Factory(httpFactory)
                            .createMediaSource(metadataItem.buildUpon().setUri(chosen.url).build())
                        val aSource = ProgressiveMediaSource.Factory(httpFactory)
                            .createMediaSource(MediaItem.fromUri(Uri.parse(audio.url)))
                        val merged = MergingMediaSource(vSource, aSource)
                        exo.setMediaSource(merged, resumePos)
                        exo.prepare()
                        if (shouldPlay) exo.play()
                    } else {
                        _state.value = _state.value.copy(playbackError = context.getString(R.string.no_video_stream))
                    }
                } else {
                    videoModeMediaId = null
                    isVideoModeActive = false
                    activeVideoHeight = null
                    val audioTrack = repository.run { cachedOrFresh.toExtractedAudio().toBestTrack() }
                    val audioItem = MediaItemConverter.toMediaItem(audioTrack)
                    val idx = c.currentMediaItemIndex.coerceAtLeast(0)
                    if (idx in 0 until c.mediaItemCount) {
                        c.replaceMediaItem(idx, audioItem)
                        c.seekTo(idx, resumePos)
                        c.prepare()
                        if (shouldPlay) c.play()
                    }
                }
            } finally {
                isSwitchingMode = false
                _state.value = _state.value.copy(isSwitchingVideoMode = false)
                refresh()
            }
        }
    }

    private fun refresh() {
        val c = controller ?: return
        val item = c.currentMediaItem
        if (item == null) {
            isVideoModeActive = false
            _state.value = PlaybackUiState(
                playbackSpeed = c.playbackParameters.speed,
                skipIntervalSeconds = settingsManager.settings.value.skipIntervalSeconds,
            )
            return
        }
        val currentIdx = c.currentMediaItemIndex.coerceAtLeast(0)
        val queueItems = (0 until c.mediaItemCount).map { idx ->
            val mi = c.getMediaItemAt(idx)
            QueueItemUi(
                index = idx,
                mediaId = mi.mediaId,
                title = mi.mediaMetadata.title?.toString().orEmpty(),
                artist = mi.mediaMetadata.artist?.toString().orEmpty(),
                artworkUrl = mi.mediaMetadata.artworkUri?.toString(),
                isCurrent = idx == currentIdx,
                sourceUrl = MediaItemConverter.sourceUrlOf(mi),
            )
        }
        val cast = castManager.state.value
        val posMs = if (cast.isCasting) cast.positionMs else c.currentPosition.coerceAtLeast(0)
        val chapters = _state.value.chapters
        val activeChapter = chapters.lastOrNull { it.startMs <= posMs }?.title

        _state.value = PlaybackUiState(
            currentMediaId = item.mediaId.takeIf { it.isNotBlank() },
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            artworkUrl = item.mediaMetadata.artworkUri?.toString(),
            sourceUrl = MediaItemConverter.sourceUrlOf(item),
            isPlaying = if (cast.isCasting) cast.isPlaying else c.isPlaying,
            positionMs = posMs,
            durationMs = if (cast.isCasting) cast.durationMs else c.duration.coerceAtLeast(0),
            isLive = c.isCurrentMediaItemLive || currentTrack()?.mimeType == StreamResolver.LIVE_MIME,
            hasMedia = true,
            playbackSpeed = c.playbackParameters.speed,
            skipIntervalSeconds = settingsManager.settings.value.skipIntervalSeconds,
            repeatMode = c.repeatMode,
            shuffleEnabled = c.shuffleModeEnabled,
            queue = queueItems,
            currentQueueIndex = currentIdx,
            isRecoveringStream = _state.value.isRecoveringStream,
            playbackError = _state.value.playbackError,
            isVideoMode = isVideoModeActive,
            isSwitchingVideoMode = isSwitchingMode,
            selectedVideoHeight = activeVideoHeight,
            availableVideoQualities = activeVideoQualities,
            chapters = chapters,
            currentChapterTitle = activeChapter,
        )
    }

    fun setQueue(tracks: List<SimpleTrack>, startIndex: Int = 0) {
        val c = controller ?: return
        videoModeMediaId = null
        isVideoModeActive = false
        activeVideoHeight = null
        val items = tracks.map(MediaItemConverter::toMediaItem)
        c.setPlaybackSpeed(settingsManager.settings.value.defaultPlaybackSpeed)
        c.setMediaItems(items, startIndex, 0L)
        c.prepare()
        c.play()
    }

    fun playOfflineQueue(tracks: List<SimpleTrack>, startIndex: Int = 0, shuffle: Boolean = false) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        videoModeMediaId = null
        isVideoModeActive = false
        activeVideoHeight = null
        c.shuffleModeEnabled = shuffle
        val items = tracks.map(MediaItemConverter::toMediaItem)
        c.setPlaybackSpeed(settingsManager.settings.value.defaultPlaybackSpeed)
        c.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
        c.prepare()
        c.play()
    }

    fun pauseForVideo() {
        val c = controller ?: return
        if (c.isPlaying) c.pause()
    }

    /** Plays [track] from an exact moment (a bookmark), whatever the resume setting is. */
    fun playAt(track: SimpleTrack, positionMs: Long) {
        val c = controller ?: return
        if (c.currentMediaItem?.mediaId != track.id) playNow(track)
        seekTo(positionMs)
        if (!castManager.state.value.isCasting) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun playNow(track: SimpleTrack) {
        val c = controller ?: return
        saveCurrentPosition(force = true)
        videoModeMediaId = null
        isVideoModeActive = false
        activeVideoHeight = null
        val startPos = if (settingsManager.settings.value.rememberResumePosition) {
            PlayerLogic.smartResumePositionMs(track.resumePositionMs, track.durationMs)
        } else {
            0L
        }
        val newItem = MediaItemConverter.toMediaItem(track)
        if (c.mediaItemCount == 0) {
            c.setPlaybackSpeed(settingsManager.settings.value.defaultPlaybackSpeed)
            c.setMediaItems(listOf(newItem), 0, startPos)
            c.prepare()
            c.play()
            return
        }
        val existingIndex = (0 until c.mediaItemCount).firstOrNull { idx ->
            c.getMediaItemAt(idx).mediaId == track.id
        }
        if (existingIndex != null) {
            c.replaceMediaItem(existingIndex, newItem)
            c.seekTo(existingIndex, startPos)
        } else {
            val insertIndex = (c.currentMediaItemIndex + 1).coerceIn(0, c.mediaItemCount)
            c.addMediaItem(insertIndex, newItem)
            c.seekTo(insertIndex, startPos)
        }
        c.prepare()
        c.play()
    }

    fun appendTrack(track: SimpleTrack) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            setQueue(listOf(track))
            return
        }
        val existingIndex = (0 until c.mediaItemCount).firstOrNull { idx ->
            c.getMediaItemAt(idx).mediaId == track.id
        }
        val newItem = MediaItemConverter.toMediaItem(track)
        if (existingIndex != null) {
            c.replaceMediaItem(existingIndex, newItem)
        } else {
            c.addMediaItem(newItem)
        }
        refresh()
    }

    fun playNext(track: SimpleTrack) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            setQueue(listOf(track))
            return
        }
        val currentIdx = c.currentMediaItemIndex.coerceAtLeast(0)
        val existingIndex = (0 until c.mediaItemCount).firstOrNull { idx ->
            c.getMediaItemAt(idx).mediaId == track.id
        }
        val newItem = MediaItemConverter.toMediaItem(track)
        if (existingIndex != null) {
            c.replaceMediaItem(existingIndex, newItem)
            if (existingIndex != currentIdx) {
                val target = if (existingIndex < currentIdx) currentIdx else (currentIdx + 1).coerceAtMost(c.mediaItemCount - 1)
                c.moveMediaItem(existingIndex, target)
            }
        } else {
            val insertIdx = (currentIdx + 1).coerceIn(0, c.mediaItemCount)
            c.addMediaItem(insertIdx, newItem)
        }
        refresh()
    }

    fun playQueueIndex(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.seekTo(index, 0L)
        c.prepare()
        c.play()
    }

    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.removeMediaItem(index)
        refresh()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val c = controller ?: return
        if (fromIndex !in 0 until c.mediaItemCount || toIndex !in 0 until c.mediaItemCount) return
        c.moveMediaItem(fromIndex, toIndex)
        refresh()
    }

    fun clearUpcomingQueue() {
        val c = controller ?: return
        val current = c.currentMediaItemIndex
        if (c.mediaItemCount <= 1 || current < 0) return
        for (idx in (c.mediaItemCount - 1) downTo 0) {
            if (idx != current) c.removeMediaItem(idx)
        }
        refresh()
    }

    fun setPlaybackSpeed(speed: Float) {
        val c = controller ?: return
        val clamped = speed.coerceIn(0.5f, 3.0f)
        c.setPlaybackSpeed(clamped)
        // A channel with its own speed keeps the newest choice.
        val author = _state.value.artist
        if (channelSpeeds.speedFor(author) != null) viewModelScope.launch { channelSpeeds.remember(author, clamped) }
        refresh()
    }

    fun startSleepTimer(minutes: Int) = sleepTimerManager.start(minutes)
    fun startSleepTimerEndOfTrack() = sleepTimerManager.startEndOfTrack()
    fun cancelSleepTimer() = sleepTimerManager.cancel()

    fun toggleSkipSilence() {
        audioEnhancementManager.setSkipSilence(!audioEnhancementManager.skipSilence.value)
    }

    fun toggleVolumeBoost() {
        audioEnhancementManager.setVolumeBoost(!audioEnhancementManager.volumeBoost.value)
    }

    fun setEqEnabled(enabled: Boolean) = equalizerManager.setEnabled(enabled)
    fun selectEqPreset(preset: EqPreset) = equalizerManager.selectPreset(preset)
    fun setEqBandLevel(bandIndex: Int, levelMb: Int) = equalizerManager.setBandLevel(bandIndex, levelMb)
    fun setBassBoost(strength: Int) = equalizerManager.setBassBoost(strength)

    fun skipForward(deltaMs: Long = settingsManager.settings.value.skipIntervalSeconds * 1000L) {
        val end = _state.value.durationMs
        val target = _state.value.positionMs + deltaMs
        // Duration is 0 until it is known (and for some live streams).
        seekTo(if (end > 0) target.coerceAtMost(end) else target)
    }

    fun skipBackward(deltaMs: Long = settingsManager.settings.value.skipIntervalSeconds * 1000L) {
        seekTo((_state.value.positionMs - deltaMs).coerceAtLeast(0L))
    }

    fun cycleRepeatMode() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        refresh()
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
        refresh()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (castManager.state.value.isCasting) {
            castManager.togglePlayPause()
            return
        }
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() = controller?.seekToNextMediaItem()
    fun previous() = controller?.seekToPreviousMediaItem()
    fun seekTo(positionMs: Long) {
        if (castManager.state.value.isCasting) {
            castManager.seekTo(positionMs)
            return
        }
        controller?.seekTo(positionMs)
        saveCurrentPosition(force = true)
    }

    fun stopAndClose() {
        val c = controller ?: return
        saveCurrentPosition(force = true)
        sleepTimerManager.cancel()
        videoModeMediaId = null
        isVideoModeActive = false
        activeVideoHeight = null
        c.stop()
        c.clearMediaItems()
        activeMediaId = null
        lastSavedPosMs = 0L
        refresh()
    }

    fun requestDownloadForCurrent() {
        val url = _state.value.sourceUrl ?: return
        if (_isLoadingDownloadOptions.value) return
        _isLoadingDownloadOptions.value = true
        viewModelScope.launch {
            when (val result = streamResolver.getMedia(url)) {
                is AppResult.Success -> if (result.value.isLive) {
                    Toast.makeText(context, R.string.live_no_download, Toast.LENGTH_SHORT).show()
                } else {
                    _downloadTarget.value = result.value
                }
                is AppResult.Failure -> Unit
            }
            _isLoadingDownloadOptions.value = false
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

    override fun onCleared() {
        saveCurrentPosition(force = true)
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }

    private companion object {
        const val MAX_RECOVERY_ATTEMPTS = 2
    }
}
