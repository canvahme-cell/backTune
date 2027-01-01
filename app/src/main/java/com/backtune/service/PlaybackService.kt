package com.backtune.service

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.backtune.MainActivity
import com.backtune.R
import com.backtune.core.AppErrorKind
import com.backtune.core.AppResult
import com.backtune.alarm.AlarmRinger
import com.backtune.data.AppSettings
import com.backtune.data.AppSettingsManager
import com.backtune.data.ContentFilter
import com.backtune.data.TrackRepository
import com.backtune.data.db.ExtrasDao
import com.backtune.extraction.Platform
import com.backtune.extraction.StreamUrlValidator
import com.backtune.extraction.UrlNormalizer
import com.backtune.player.AbRepeat
import com.backtune.player.ActivePlayerHolder
import com.backtune.player.CacheRoutingDataSource
import com.backtune.player.CastManager
import com.backtune.player.ChannelSpeeds
import com.backtune.player.Crossfader
import com.backtune.player.ListenLogger
import com.backtune.player.Prayer
import com.backtune.player.PrayerTimes
import com.backtune.player.ResolverAwareErrorPolicy
import com.backtune.player.SleepTimerState
import com.backtune.player.label
import com.backtune.player.AudioEnhancementManager
import com.backtune.player.EqualizerManager
import com.backtune.player.EqualizerUiState
import com.backtune.player.LibraryBrowser
import com.backtune.player.MediaItemConverter
import com.backtune.player.QueueStore
import com.backtune.player.SavedQueue
import com.backtune.player.SimpleTrack
import com.backtune.player.SkipSegment
import com.backtune.player.SleepTimerManager
import com.backtune.player.SponsorBlockClient
import com.backtune.player.StreamCache
import com.backtune.player.StreamResolver
import com.backtune.widget.NowPlayingWidgetState
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException
import javax.inject.Inject

/**
 * Owns the player. Besides plain playback it:
 * - resolves lazy queue items to stream URLs just before they load,
 * - caches streamed audio on disk,
 * - saves the queue and restores it on the next start,
 * - keeps playing related tracks when the queue runs out (radio),
 * - skips SponsorBlock segments, fades between tracks, levels loudness,
 * - serves a browse tree to Android Auto, with a Favorite button in the
 *   notification and system media controls,
 * - keeps the home-screen widget up to date.
 */
@AndroidEntryPoint
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var sleepTimerManager: SleepTimerManager
    @Inject lateinit var audioEnhancementManager: AudioEnhancementManager
    @Inject lateinit var equalizerManager: EqualizerManager
    @Inject lateinit var activePlayerHolder: ActivePlayerHolder
    @Inject lateinit var streamResolver: StreamResolver
    @Inject lateinit var trackRepository: TrackRepository
    @Inject lateinit var settingsManager: AppSettingsManager
    @Inject lateinit var streamCache: StreamCache
    @Inject lateinit var queueStore: QueueStore
    @Inject lateinit var sponsorBlock: SponsorBlockClient
    @Inject lateinit var libraryBrowser: LibraryBrowser
    @Inject lateinit var abRepeat: AbRepeat
    @Inject lateinit var channelSpeeds: ChannelSpeeds
    @Inject lateinit var contentFilter: ContentFilter
    @Inject lateinit var extrasDao: ExtrasDao
    @Inject lateinit var castManager: CastManager
    @Inject lateinit var alarmRinger: AlarmRinger

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val jobs = mutableListOf<Job>()
    private var mediaSession: MediaLibrarySession? = null
    private var exoPlayer: ExoPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var dynamics: DynamicsProcessing? = null

    /** Unplayable items skipped in a row; stops a fully broken queue from looping. */
    private var consecutiveSkips = 0
    private var sleepFadeVolume = 1f
    private var transitionVolume = 1f
    private var radioSeedUrl: String? = null
    private var saveQueueJob: Job? = null
    private var segments: List<SkipSegment> = emptyList()
    private var segmentsForId: String? = null
    private val skippedSegments = mutableSetOf<SkipSegment>()
    private var currentIsFavorite = false
    private lateinit var listenLogger: ListenLogger
    private lateinit var crossfader: Crossfader
    /** Speed to go back to after a channel with its own speed; null while none applies. */
    private var speedBeforeChannel: Float? = null
    private var currentTrack: SimpleTrack? = null
    private var lastPrayerCheckMs = 0L
    private var handledPrayer: Pair<Prayer, java.time.LocalDate>? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(buildMediaSourceFactory())
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()

        listenLogger = ListenLogger(extrasDao, CoroutineScope(SupervisorJob() + Dispatchers.IO))
        crossfader = Crossfader(this, player, ::buildMediaSourceFactory)
        limitLiveVideo(player)
        player.addListener(PlayerEvents(player))
        exoPlayer = player
        activePlayerHolder.attach(player)
        restoreQueue(player)

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(sessionActivity)
            .build()
        updateCustomLayout()

        jobs += serviceScope.launch {
            sleepTimerManager.fadeVolume.collect { volume ->
                sleepFadeVolume = volume
                applyVolume()
            }
        }
        jobs += serviceScope.launch {
            sleepTimerManager.expired.collect {
                player.pause()
                sleepFadeVolume = 1f
                applyVolume()
            }
        }
        jobs += serviceScope.launch {
            audioEnhancementManager.skipSilence.collect { player.skipSilenceEnabled = it }
        }
        jobs += serviceScope.launch {
            audioEnhancementManager.volumeBoost.collect(::applyVolumeBoost)
        }
        jobs += serviceScope.launch {
            equalizerManager.state.collect(::applyEqualizerState)
        }
        jobs += serviceScope.launch {
            settingsManager.settings.map { it.normalizeVolume }.distinctUntilChanged()
                .collect(::applyNormalization)
        }
        jobs += serviceScope.launch { playbackTicker(player) }
        // Also covers the first load, which can finish after the queue is restored.
        jobs += serviceScope.launch { channelSpeeds.speeds.collect { applyChannelSpeed(player) } }
    }

    // ---- Data sources ------------------------------------------------------

    private fun buildMediaSourceFactory(): DefaultMediaSourceFactory =
        DefaultMediaSourceFactory(buildDataSourceFactory())
            .setLoadErrorHandlingPolicy(ResolverAwareErrorPolicy())

    /** Live streams carry video even when only listening; keep that to the smallest size. */
    private fun limitLiveVideo(player: ExoPlayer) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(LIVE_AUDIO_MAX_WIDTH, LIVE_AUDIO_MAX_HEIGHT)
            .build()
    }

    private fun buildDataSourceFactory(): DataSource.Factory {
        val upstream = DefaultDataSource.Factory(this)
        val cached = CacheDataSource.Factory()
            .setCache(streamCache.cache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // Choose per load, so the Settings switch applies without a restart.
        val chooser = DataSource.Factory {
            CacheRoutingDataSource(cached, upstream) { settingsManager.settings.value.streamCache }
        }
        // Lazy queue items (backtune://stream?…) become real stream URLs here,
        // on the loader thread, right before each one loads.
        return ResolvingDataSource.Factory(chooser) { spec -> resolveLazyDataSpec(spec) }
    }

    private fun resolveLazyDataSpec(spec: DataSpec): DataSpec {
        val uri = spec.uri
        if (!StreamResolver.isLazyUri(uri)) return spec
        val source = StreamResolver.sourceOf(uri)
            ?: throw DataSourceException("Missing source URL", null, StreamResolver.ERROR_CODE_UNRESOLVABLE)
        val hint = StreamResolver.hintOf(uri)
        if (hint != null && !StreamUrlValidator.isExpiredOrStale(hint, lastPlayedAtMs = 0L)) {
            return resolved(spec, source, hint)
        }
        return when (val res = runBlocking { streamResolver.resolveAudio(source) }) {
            is AppResult.Success -> {
                val live = res.value.mimeType == StreamResolver.LIVE_MIME
                if (live != StreamResolver.isLiveUri(uri)) {
                    throw DataSourceException("Live status changed", null, StreamResolver.ERROR_CODE_WRONG_KIND)
                }
                if (live) spec.withUri(Uri.parse(res.value.url)) else resolved(spec, source, res.value.url)
            }
            // Network trouble: a plain IOException, so the normal retry/recovery path runs.
            is AppResult.Failure -> if (res.error.kind == AppErrorKind.NETWORK) {
                throw IOException(res.error.message ?: "Network error", res.error.cause)
            } else {
                // Removed, private or region-blocked: nothing to retry, skip it.
                throw DataSourceException(
                    res.error.message ?: "Stream unavailable",
                    res.error.cause,
                    StreamResolver.ERROR_CODE_UNRESOLVABLE,
                )
            }
        }
    }

    private fun resolved(spec: DataSpec, source: String, streamUrl: String): DataSpec =
        spec.buildUpon()
            .setUri(Uri.parse(streamUrl))
            .setKey(StreamCache.keyFor(source, streamUrl))
            .build()

    // ---- Player events -----------------------------------------------------

    private inner class PlayerEvents(private val player: ExoPlayer) : Player.Listener {

        override fun onAudioSessionIdChanged(audioSessionId: Int) = attachAudioEffects(audioSessionId)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            listenLogger.finish()
            currentTrack = mediaItem?.let(MediaItemConverter::toSimpleTrack)
            abRepeat.onTrackChanged(mediaItem?.mediaId)
            applyChannelSpeed(player)
            limitLiveVideo(player)
            val id = mediaItem?.mediaId
            if (!id.isNullOrBlank() && !id.startsWith("offline:")) {
                serviceScope.launch { trackRepository.markPlayed(id) }
            }
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                sleepTimerManager.consumeEndOfTrackIfActive()
            ) {
                player.pause()
            }
            // A crossfade starts silent and is brought up tick by tick.
            transitionVolume = if (crossfader.isFading) 0f else 1f
            applyVolume()
            loadSegments(mediaItem)
            refreshFavoriteState(mediaItem)
            maybeExtendWithRadio(player)
            scheduleQueueSave()
            publishWidget()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                maybeExtendWithRadio(player)
                scheduleQueueSave()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) consecutiveSkips = 0 else saveQueueNow()
            if (!isPlaying && !player.playWhenReady) listenLogger.finish()
            crossfader.onMainPlayingChanged(isPlaying)
            publishWidget()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                activePlayerHolder.onPausedByFocusLoss()
            } else {
                activePlayerHolder.clearFocusLossPause()
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) = scheduleQueueSave()
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = scheduleQueueSave()

        override fun onPlayerError(error: PlaybackException) {
            when (error.errorCode) {
                StreamResolver.ERROR_CODE_UNRESOLVABLE -> skipUnplayable(player)
                StreamResolver.ERROR_CODE_WRONG_KIND -> switchLiveKind(player, error)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED &&
                sleepTimerManager.consumeEndOfTrackIfActive()
            ) {
                player.pause()
            }
        }
    }

    /** Re-queues an item as live (or no longer live) once that is known, and carries on. */
    private fun switchLiveKind(player: ExoPlayer, error: PlaybackException) {
        val timeline = player.currentTimeline
        val period = (error as? ExoPlaybackException)?.mediaPeriodId
            ?.let { timeline.getIndexOfPeriod(it.periodUid) } ?: C.INDEX_UNSET
        val index = if (period == C.INDEX_UNSET) player.currentMediaItemIndex
        else timeline.getPeriod(period, Timeline.Period()).windowIndex
        if (index !in 0 until player.mediaItemCount) return
        val track = MediaItemConverter.toSimpleTrack(player.getMediaItemAt(index))
        val mime = if (track.mimeType == StreamResolver.LIVE_MIME) "audio/mp4" else StreamResolver.LIVE_MIME
        player.replaceMediaItem(index, MediaItemConverter.toMediaItem(track.copy(streamUrl = "", mimeType = mime)))
        player.prepare()
        serviceScope.launch { trackRepository.updateStreamUrl(track.id, "", mime) }
    }

    private fun applyChannelSpeed(player: ExoPlayer) {
        val own = currentTrack?.author?.let(channelSpeeds::speedFor)
        val before = speedBeforeChannel
        if (own != null) {
            if (before == null) speedBeforeChannel = player.playbackParameters.speed
            if (player.playbackParameters.speed != own) player.setPlaybackSpeed(own)
        } else if (before != null) {
            speedBeforeChannel = null
            player.setPlaybackSpeed(before)
        }
    }

    /** Pauses once when a prayer time begins; pressing play again is respected. */
    private fun pauseForPrayer(player: ExoPlayer, settings: AppSettings) {
        val now = System.currentTimeMillis()
        // An alarm set for Fajr must not be silenced by Fajr beginning.
        if (alarmRinger.isRinging) return
        if (!settings.prayerPause || settings.prayerPlace.isBlank() || now - lastPrayerCheckMs < PRAYER_CHECK_MS) return
        lastPrayerCheckMs = now
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val times = PrayerTimes.forDate(
            today, settings.prayerLatitude, settings.prayerLongitude, zone,
            settings.prayerHanafiAsr, settings.prayerOffsetMinutes,
        )
        val prayer = PrayerTimes.startedWithin(times, now, PRAYER_WINDOW_MS) ?: return
        if (handledPrayer == prayer to today) return
        handledPrayer = prayer to today
        player.pause()
        toast(getString(R.string.prayer_paused, getString(prayer.label())))
    }

    private fun skipUnplayable(player: ExoPlayer) {
        val title = player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
        consecutiveSkips++
        if (player.hasNextMediaItem() && consecutiveSkips < player.mediaItemCount) {
            toast(getString(R.string.track_skipped_unavailable, title))
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        } else {
            consecutiveSkips = 0
            toast(getString(R.string.track_unavailable, title))
        }
    }

    // ---- Ticker: SponsorBlock, smooth transitions, periodic save ----------

    private suspend fun playbackTicker(player: ExoPlayer) {
        var ticks = 0
        var lastTickMs = SystemClock.elapsedRealtime()
        while (true) {
            // Land close to the crossover point instead of up to a tick late.
            delay(crossfader.msToCrossover()?.coerceIn(10L, TICK_MS) ?: if (crossfader.isFading) FADE_TICK_MS else TICK_MS)
            val nowMs = SystemClock.elapsedRealtime()
            val elapsedMs = nowMs - lastTickMs
            lastTickMs = nowMs
            // The incoming track may still be loading while the outgoing one fades.
            if (!player.isPlaying && !crossfader.isFading) continue
            val settings = settingsManager.settings.value
            val position = player.currentPosition
            currentTrack?.takeIf { player.isPlaying }?.let { listenLogger.onPlaying(it, elapsedMs) }
            pauseForPrayer(player, settings)
            abRepeat.jumpTarget(position)?.let { player.seekTo(it) }
            val crossfadeAllowed = abRepeat.section.value == null &&
                sleepTimerManager.state.value != SleepTimerState.EndOfTrack
            val crossfade = crossfader.onTick(settings.crossfadeSeconds, crossfadeAllowed, sleepFadeVolume)
            if (settings.sponsorBlock) skipSegmentIfInside(player, position)
            transitionVolume = when {
                settings.crossfadeSeconds > 0 -> crossfade
                settings.smoothTransitions -> transitionGain(position, player.duration, player.hasNextMediaItem())
                else -> 1f
            }
            applyVolume()
            if (++ticks % (QUEUE_SAVE_INTERVAL_MS / TICK_MS).toInt() == 0) saveQueueNow()
        }
    }

    private fun skipSegmentIfInside(player: ExoPlayer, positionMs: Long) {
        val segment = segments.firstOrNull { positionMs in it.startMs until (it.endMs - 500) }
            ?: return
        if (!skippedSegments.add(segment)) return
        player.seekTo(segment.endMs)
        toast(getString(R.string.sponsor_skipped, segmentLabel(segment.category)))
    }

    private fun segmentLabel(category: String) = getString(
        when (category) {
            "sponsor" -> R.string.sponsor_cat_sponsor
            "selfpromo" -> R.string.sponsor_cat_selfpromo
            "interaction" -> R.string.sponsor_cat_interaction
            else -> R.string.sponsor_cat_offtopic
        }
    )

    private fun loadSegments(item: MediaItem?) {
        segments = emptyList()
        skippedSegments.clear()
        val source = item?.let(MediaItemConverter::sourceUrlOf) ?: return
        if (!settingsManager.settings.value.sponsorBlock) return
        if (UrlNormalizer.detectPlatform(source) != Platform.YOUTUBE) return
        val forId = item.mediaId
        segmentsForId = forId
        serviceScope.launch {
            val found = sponsorBlock.segmentsFor(source)
            if (segmentsForId == forId) segments = found
        }
    }

    private fun applyVolume() {
        exoPlayer?.volume = (sleepFadeVolume * transitionVolume).coerceIn(0f, 1f)
    }

    // ---- Radio -------------------------------------------------------------

    /** Near the end of the queue, append tracks related to the current one. */
    private fun maybeExtendWithRadio(player: ExoPlayer) {
        if (!settingsManager.settings.value.autoplayRadio) return
        if (player.repeatMode != Player.REPEAT_MODE_OFF || player.mediaItemCount == 0) return
        if (player.mediaItemCount - player.currentMediaItemIndex > RADIO_LOOKAHEAD) return
        val item = player.currentMediaItem ?: return
        if (item.mediaId.startsWith("offline:")) return
        val source = MediaItemConverter.sourceUrlOf(item) ?: return
        if (source == radioSeedUrl) return
        radioSeedUrl = source
        serviceScope.launch {
            val media = (streamResolver.getMedia(source) as? AppResult.Success)?.value ?: return@launch
            val blocked = contentFilter.currentKeys()
            val inQueue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
            val additions = media.related
                .filter { it.url !in inQueue && UrlNormalizer.detectPlatform(it.url) == Platform.YOUTUBE }
                .filter { ContentFilter.allows(blocked, it.url, it.author) }
                .distinctBy { it.url }
                .take(RADIO_BATCH)
                .map { r ->
                    MediaItemConverter.toMediaItem(
                        SimpleTrack(
                            id = r.url,
                            title = r.title,
                            author = r.author,
                            durationMs = r.durationMs,
                            thumbnailUrl = r.thumbnailUrl,
                            streamUrl = "",
                            mimeType = "audio/mp4",
                            sourceUrl = r.url,
                        )
                    )
                }
            if (additions.isNotEmpty()) player.addMediaItems(additions)
        }
    }

    // ---- Queue persistence -------------------------------------------------

    private fun restoreQueue(player: ExoPlayer) {
        val saved = queueStore.load() ?: return
        player.setMediaItems(saved.tracks.map(MediaItemConverter::toMediaItem), saved.index, saved.positionMs)
        player.shuffleModeEnabled = saved.shuffle
        player.repeatMode = saved.repeatMode
        // Not prepared: nothing loads until the user presses play.
    }

    private fun snapshotQueue(): SavedQueue? {
        val player = exoPlayer ?: return null
        if (player.mediaItemCount == 0) return null
        val tracks = (0 until player.mediaItemCount).map { MediaItemConverter.toSimpleTrack(player.getMediaItemAt(it)) }
        return SavedQueue(
            tracks = tracks,
            index = player.currentMediaItemIndex.coerceAtLeast(0),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
    }

    private fun scheduleQueueSave() {
        saveQueueJob?.cancel()
        saveQueueJob = serviceScope.launch {
            delay(1_000)
            saveQueueNow()
        }
    }

    private fun saveQueueNow() {
        val snapshot = snapshotQueue()
        serviceScope.launch(Dispatchers.IO) {
            if (snapshot == null) queueStore.clear() else queueStore.save(snapshot)
        }
    }

    // ---- Favorites in the notification -------------------------------------

    private fun refreshFavoriteState(item: MediaItem?) {
        val id = item?.mediaId
        if (id.isNullOrBlank() || id.startsWith("offline:")) {
            currentIsFavorite = false
            updateCustomLayout()
            return
        }
        serviceScope.launch {
            currentIsFavorite = trackRepository.getById(id)?.saved == true
            updateCustomLayout()
        }
    }

    private fun toggleFavorite() {
        val id = exoPlayer?.currentMediaItem?.mediaId ?: return
        if (id.startsWith("offline:")) return
        serviceScope.launch {
            val now = !(trackRepository.getById(id)?.saved ?: false)
            trackRepository.setSaved(id, now)
            currentIsFavorite = now
            updateCustomLayout()
        }
    }

    private fun updateCustomLayout() {
        val session = mediaSession ?: return
        val favorite = CommandButton.Builder()
            .setDisplayName(getString(if (currentIsFavorite) R.string.action_unfavorite else R.string.action_favorite))
            .setIconResId(if (currentIsFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
            .setSessionCommand(SessionCommand(COMMAND_FAVORITE, Bundle.EMPTY))
            .build()
        val replay = CommandButton.Builder()
            .setDisplayName(getString(R.string.action_back_10))
            .setIconResId(R.drawable.ic_replay)
            .setPlayerCommand(Player.COMMAND_SEEK_BACK)
            .build()
        session.setCustomLayout(ImmutableList.of(replay, favorite))
    }

    // ---- Widget --------------------------------------------------------------

    private fun publishWidget() {
        val player = exoPlayer ?: return
        val meta = player.currentMediaItem?.mediaMetadata
        val title = meta?.title?.toString().orEmpty()
        val artist = meta?.artist?.toString().orEmpty()
        val art = meta?.artworkUri?.toString()
        val playing = player.isPlaying
        serviceScope.launch { NowPlayingWidgetState.publish(applicationContext, title, artist, playing, art) }
    }

    // ---- Session / library callback -----------------------------------------

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val base = super.onConnect(session, controller)
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    base.availableSessionCommands.buildUpon()
                        .add(SessionCommand(COMMAND_FAVORITE, Bundle.EMPTY))
                        .build()
                )
                .setAvailablePlayerCommands(base.availablePlayerCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == COMMAND_FAVORITE) toggleFavorite()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(libraryBrowser.rootItem(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            val all = libraryBrowser.children(parentId)
            val from = (page * pageSize).coerceAtMost(all.size)
            val to = (from + pageSize).coerceAtMost(all.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future {
            val track = libraryBrowser.expand(mediaId)?.let { (list, i) -> list.getOrNull(i) }
                ?: libraryBrowser.resolve(mediaId)
            if (track != null) LibraryResult.ofItem(MediaItemConverter.toMediaItem(track), null)
            else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        }

        /** In-app items arrive complete; browser/Auto items carry only an id. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = serviceScope.future {
            mediaItems.mapNotNull { item ->
                if (item.localConfiguration != null) return@mapNotNull item
                val track = libraryBrowser.expand(item.mediaId)?.let { (list, i) -> list.getOrNull(i) }
                    ?: libraryBrowser.resolve(item.mediaId)
                track?.let(MediaItemConverter::toMediaItem)
            }.toMutableList()
        }

        /** Picking one track from a list in Auto queues that whole list. */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val single = mediaItems.singleOrNull()
            if (single == null || single.localConfiguration != null) {
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            return serviceScope.future {
                val expanded = libraryBrowser.expand(single.mediaId)
                if (expanded != null && expanded.first.isNotEmpty()) {
                    MediaSession.MediaItemsWithStartPosition(
                        expanded.first.map(MediaItemConverter::toMediaItem),
                        expanded.second,
                        C.TIME_UNSET,
                    )
                } else {
                    val track = libraryBrowser.resolve(single.mediaId)
                    MediaSession.MediaItemsWithStartPosition(
                        listOfNotNull(track?.let(MediaItemConverter::toMediaItem)),
                        0,
                        C.TIME_UNSET,
                    )
                }
            }
        }

        /** System media controls (Android 13+) "resume" after a restart. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = queueStore.load()
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException("No saved queue"))
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    saved.tracks.map(MediaItemConverter::toMediaItem),
                    saved.index,
                    saved.positionMs,
                )
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    // ---- Audio effects ------------------------------------------------------

    private fun attachAudioEffects(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return

        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = runCatching {
            LoudnessEnhancer(audioSessionId).apply {
                val enabled = audioEnhancementManager.volumeBoost.value
                setTargetGain(if (enabled) BOOST_GAIN_MB else 0)
                this.enabled = enabled
            }
        }.getOrNull()

        runCatching { equalizer?.release() }
        equalizer = runCatching {
            Equalizer(0, audioSessionId).apply {
                val bands = numberOfBands.toInt()
                val range = bandLevelRange
                val labels = (0 until bands).map { b ->
                    val hz = getCenterFreq(b.toShort()) / 1000
                    if (hz >= 1000) "${hz / 1000}kHz" else "${hz}Hz"
                }
                equalizerManager.configureHardwareRanges(
                    bandLabels = labels,
                    minMb = range[0].toInt(),
                    maxMb = range[1].toInt(),
                )
            }
        }.getOrNull()

        runCatching { bassBoost?.release() }
        bassBoost = runCatching { BassBoost(0, audioSessionId) }.getOrNull()

        runCatching { dynamics?.release() }
        dynamics = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { buildLeveler(audioSessionId) }.getOrNull()
        } else {
            null
        }

        applyEqualizerState(equalizerManager.state.value)
        applyNormalization(settingsManager.settings.value.normalizeVolume)
    }

    /**
     * "Normalize volume": a gentle single-band compressor plus limiter, so
     * quiet and loud uploads end up at a similar level.
     */
    private fun buildLeveler(audioSessionId: Int): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2,
            false, 0,
            true, 1,
            false, 0,
            true,
        ).build()
        return DynamicsProcessing(0, audioSessionId, config).apply {
            setMbcBandAllChannelsTo(
                0,
                DynamicsProcessing.MbcBand(
                    true, 20_000f, 15f, 300f, 3f, -28f, 6f, -90f, 1f, 0f, 8f,
                ),
            )
            setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -2f, 0f),
            )
            enabled = false
        }
    }

    private fun applyNormalization(enabled: Boolean) {
        runCatching { dynamics?.enabled = enabled }
    }

    private fun applyVolumeBoost(enabled: Boolean) {
        val enhancer = loudnessEnhancer
        if (enhancer == null) {
            exoPlayer?.audioSessionId?.let(::attachAudioEffects)
            return
        }
        runCatching {
            enhancer.setTargetGain(if (enabled) BOOST_GAIN_MB else 0)
            enhancer.enabled = enabled
        }
    }

    private fun applyEqualizerState(eqState: EqualizerUiState) {
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = eqState.enabled
                val bands = eq.numberOfBands.toInt()
                for (i in 0 until minOf(bands, eqState.bandLevelsMb.size)) {
                    eq.setBandLevel(i.toShort(), eqState.bandLevelsMb[i].toShort())
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = eqState.enabled && eqState.bassBoostStrength > 0
                if (bb.strengthSupported) bb.setStrength(eqState.bassBoostStrength.toShort())
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    /** The alarm clock starts playback here; everything else is left to Media3. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == AlarmRinger.ACTION_RING) {
            exoPlayer?.let { alarmRinger.ring(this, it, serviceScope) }
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveQueueNow()
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        snapshotQueue()?.let(queueStore::save)
        listenLogger.finish()
        crossfader.release()
        alarmRinger.silenceFallback()
        jobs.forEach { it.cancel() }
        jobs.clear()
        serviceScope.cancel()
        activePlayerHolder.attach(null)
        runCatching { loudnessEnhancer?.release() }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { dynamics?.release() }
        loudnessEnhancer = null
        equalizer = null
        bassBoost = null
        dynamics = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        exoPlayer = null
        super.onDestroy()
    }

    companion object {
        private const val BOOST_GAIN_MB = 900
        private const val TICK_MS = 250L
        private const val QUEUE_SAVE_INTERVAL_MS = 10_000L
        private const val RADIO_LOOKAHEAD = 2
        private const val RADIO_BATCH = 10
        private const val FADE_MS = 2_500L
        private const val FADE_TICK_MS = 50L
        private const val PRAYER_CHECK_MS = 10_000L
        private const val PRAYER_WINDOW_MS = 60_000L
        private const val LIVE_AUDIO_MAX_WIDTH = 426
        private const val LIVE_AUDIO_MAX_HEIGHT = 240
        const val COMMAND_FAVORITE = "com.backtune.FAVORITE"

        /**
         * Volume for a short fade-out before a track change and fade-in after
         * it. Pure function of position, so it is unit-tested.
         */
        fun transitionGain(positionMs: Long, durationMs: Long, hasNext: Boolean): Float {
            val fadeIn = (positionMs.toFloat() / (FADE_MS / 2)).coerceIn(0.15f, 1f)
            if (!hasNext || durationMs <= 0 || durationMs == C.TIME_UNSET) return fadeIn
            val remaining = durationMs - positionMs
            val fadeOut = (remaining.toFloat() / FADE_MS).coerceIn(0.15f, 1f)
            return minOf(fadeIn, fadeOut)
        }
    }
}
