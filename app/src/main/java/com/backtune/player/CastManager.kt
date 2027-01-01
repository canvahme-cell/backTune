package com.backtune.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.backtune.R
import com.backtune.core.AppResult
import com.backtune.download.BatchDownloader
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.NotificationOptions
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.images.WebImage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

data class CastDevice(val id: String, val name: String)

data class CastState(
    /** Name of the connected device, or null while playing on the phone. */
    val deviceName: String? = null,
    val isConnecting: Boolean = false,
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: String? = null,
) {
    val isCasting: Boolean get() = deviceName != null
}

/** Reads by the Cast SDK, named in the manifest. Uses Google's standard receiver. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        .setCastMediaOptions(
            CastMediaOptions.Builder()
                // BackTune has its own media session; a second one would fight it.
                .setMediaSessionEnabled(false)
                .setNotificationOptions(NotificationOptions.Builder().build())
                .build()
        )
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/**
 * Plays the queue on a Chromecast or Google TV. The phone's player stays paused
 * and keeps the queue; whatever track it is on is sent to the TV, and when that
 * ends the queue moves on.
 */
@Singleton
class CastManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamResolver: StreamResolver,
    private val playerHolder: ActivePlayerHolder,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val selector = MediaRouteSelector.Builder()
        .addControlCategory(
            CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        )
        .build()

    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private val _state = MutableStateFlow(CastState())
    val state: StateFlow<CastState> = _state.asStateFlow()

    /** False on phones without Google Play services, where Cast can't work. */
    val isSupported: Boolean by lazy {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }

    private var initialised = false
    private var session: CastSession? = null
    private var loadJob: Job? = null
    private var watchedPlayer: ExoPlayer? = null

    private val client: RemoteMediaClient? get() = session?.remoteMediaClient

    // ---- Finding and choosing a device ----

    fun startDiscovery() {
        if (!isSupported) return
        initialise()
        MediaRouter.getInstance(context)
            .addCallback(selector, routeCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        refreshDevices()
    }

    fun stopDiscovery() {
        if (isSupported) MediaRouter.getInstance(context).removeCallback(routeCallback)
    }

    fun connect(deviceId: String) {
        val route = MediaRouter.getInstance(context).routes.firstOrNull { it.id == deviceId } ?: return
        _state.value = CastState(isConnecting = true)
        route.select()
    }

    fun disconnect() {
        runCatching { CastContext.getSharedInstance()?.sessionManager?.endCurrentSession(true) }
    }

    private fun initialise() {
        if (initialised) return
        initialised = true
        CastContext.getSharedInstance(context, Executors.newSingleThreadExecutor())
            .addOnSuccessListener { cast ->
                cast.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
                cast.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let(::onConnected)
            }
            .addOnFailureListener { initialised = false }
    }

    private val routeCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices()
    }

    private fun refreshDevices() {
        _devices.value = MediaRouter.getInstance(context).routes
            .filter { !it.isDefaultOrBluetooth && it.isEnabled && it.matchesSelector(selector) }
            .map { CastDevice(it.id, it.name) }
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(s: CastSession) = Unit
        override fun onSessionStarted(s: CastSession, sessionId: String) = onConnected(s)
        override fun onSessionStartFailed(s: CastSession, error: Int) {
            _state.value = CastState(error = context.getString(R.string.cast_connect_failed))
        }
        override fun onSessionEnding(s: CastSession) = Unit
        override fun onSessionEnded(s: CastSession, error: Int) = onDisconnected()
        override fun onSessionResuming(s: CastSession, sessionId: String) = Unit
        override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) = onConnected(s)
        override fun onSessionResumeFailed(s: CastSession, error: Int) = onDisconnected()
        override fun onSessionSuspended(s: CastSession, reason: Int) = Unit
    }

    private fun onConnected(s: CastSession) {
        if (session === s) return
        session = s
        _state.value = CastState(deviceName = s.castDevice?.friendlyName ?: context.getString(R.string.cast_device))
        s.remoteMediaClient?.registerCallback(clientCallback)
        s.remoteMediaClient?.addProgressListener(progress, 1_000L)
        val player = playerHolder.player.value ?: return
        watchedPlayer = player
        player.addListener(localListener)
        val position = player.currentPosition
        player.pause()
        // Rejoining a session that is already playing must not restart the song.
        if (client?.hasMediaSession() != true) loadCurrent(position) else refreshState()
    }

    private fun onDisconnected() {
        val at = _state.value.positionMs
        loadJob?.cancel()
        session?.remoteMediaClient?.unregisterCallback(clientCallback)
        session?.remoteMediaClient?.removeProgressListener(progress)
        session = null
        watchedPlayer?.removeListener(localListener)
        // Carry on from the same place on the phone, when the user presses play.
        if (at > 0) watchedPlayer?.seekTo(at)
        watchedPlayer = null
        _state.value = CastState()
    }

    // ---- Following the phone's queue ----

    private val localListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem == null) client?.stop() else loadCurrent(watchedPlayer?.currentPosition ?: 0L)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Play pressed anywhere (notification, widget, a new song) means: play on the TV.
            if (playWhenReady) {
                watchedPlayer?.pause()
                if (!_state.value.isLoading) client?.play()
            }
        }
    }

    private fun loadCurrent(positionMs: Long) {
        val item = playerHolder.player.value?.currentMediaItem ?: return
        val track = MediaItemConverter.toSimpleTrack(item)
        loadJob?.cancel()
        if (!track.sourceUrl.startsWith("http")) {
            client?.stop()
            _state.value = _state.value.copy(isLoading = false, error = context.getString(R.string.cast_local_only))
            return
        }
        _state.value = _state.value.copy(isLoading = true, error = null, positionMs = positionMs, durationMs = track.durationMs)
        loadJob = scope.launch {
            val media = (streamResolver.getMedia(track.sourceUrl) as? AppResult.Success)?.value
            val stream = media?.let { BatchDownloader.pickAudio(it.audioStreams) }
            val remote = client
            if (stream == null || remote == null) {
                _state.value = _state.value.copy(isLoading = false, error = context.getString(R.string.error_generic))
                return@launch
            }
            val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
                putString(MediaMetadata.KEY_TITLE, track.title)
                putString(MediaMetadata.KEY_ARTIST, track.author)
                track.thumbnailUrl?.let { addImage(WebImage(Uri.parse(it))) }
            }
            val info = MediaInfo.Builder(stream.url)
                .setContentType(stream.mimeType)
                .setStreamType(if (media.isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
                .setMetadata(metadata)
                .build()
            remote.load(
                MediaLoadRequestData.Builder()
                    .setMediaInfo(info)
                    .setAutoplay(true)
                    .setCurrentTime(if (media.isLive) 0L else positionMs)
                    .build()
            ).setResultCallback { result ->
                if (!result.status.isSuccess && session != null) {
                    _state.value = _state.value.copy(isLoading = false, error = context.getString(R.string.cast_load_failed))
                }
            }
        }
    }

    // ---- What the TV reports ----

    private val clientCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val remote = client ?: return
            if (remote.playerState == MediaStatus.PLAYER_STATE_IDLE &&
                remote.idleReason == MediaStatus.IDLE_REASON_FINISHED && !_state.value.isLoading
            ) {
                _state.value = _state.value.copy(isPlaying = false)
                watchedPlayer?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem()
                return
            }
            refreshState()
        }
    }

    private val progress = RemoteMediaClient.ProgressListener { _, _ -> refreshState() }

    private fun refreshState() {
        val remote = client ?: return
        val active = remote.isPlaying || remote.isPaused
        _state.value = _state.value.copy(
            isPlaying = remote.isPlaying,
            isLoading = _state.value.isLoading && !active,
            positionMs = if (active) remote.approximateStreamPosition else _state.value.positionMs,
            durationMs = remote.streamDuration.takeIf { it > 0 } ?: _state.value.durationMs,
        )
    }

    // ---- Controls ----

    fun togglePlayPause() {
        val remote = client ?: return
        if (!remote.hasMediaSession()) loadCurrent(_state.value.positionMs) else remote.togglePlayback()
    }

    fun seekTo(positionMs: Long) {
        client?.seek(MediaSeekOptions.Builder().setPosition(positionMs.coerceAtLeast(0L)).build())
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }
}
