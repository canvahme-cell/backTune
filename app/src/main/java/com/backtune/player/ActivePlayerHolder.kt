package com.backtune.player

import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exposes the in-process ExoPlayer instance owned by PlaybackService so
 * PlayerScreen can attach a video surface cleanly when switching to Video mode.
 */
@Singleton
class ActivePlayerHolder @Inject constructor() {
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    /** When another app (e.g. YouTube) took audio focus and paused us; 0 if not. */
    @Volatile
    private var focusLossPausedAtMs = 0L

    fun attach(exoPlayer: ExoPlayer?) {
        _player.value = exoPlayer
        if (exoPlayer == null) focusLossPausedAtMs = 0L
    }

    fun onPausedByFocusLoss() {
        focusLossPausedAtMs = System.currentTimeMillis()
    }

    /** Any user pause or resume ends the "interrupted" state. */
    fun clearFocusLossPause() {
        focusLossPausedAtMs = 0L
    }

    /**
     * Called when a link is shared in from YouTube/Facebook. Opening that app
     * usually steals audio focus and pauses us; if that happened recently,
     * carry on playing as if nothing had interrupted.
     */
    fun resumeIfInterruptedByFocusLoss() {
        val pausedAt = focusLossPausedAtMs
        if (pausedAt == 0L || System.currentTimeMillis() - pausedAt > RESUME_WINDOW_MS) return
        val p = _player.value ?: return
        if (p.mediaItemCount == 0 || p.playWhenReady) return
        focusLossPausedAtMs = 0L
        p.play()
    }

    private companion object {
        const val RESUME_WINDOW_MS = 30 * 60 * 1000L
    }
}
