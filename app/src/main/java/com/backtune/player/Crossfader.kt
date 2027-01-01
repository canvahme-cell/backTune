package com.backtune.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource

/**
 * True crossfade with two players. Shortly before the end, a helper player gets
 * the outgoing track ready at the crossover point. There it takes over the tail
 * of that track while the main player moves on, so both sound at once and the
 * queue, notification and controls keep following the main player.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class Crossfader(
    private val context: Context,
    private val main: ExoPlayer,
    private val mediaSourceFactory: () -> MediaSource.Factory,
) {
    private var helper: ExoPlayer? = null
    private var preparedFor: MediaItem? = null
    private var crossoverMs = 0L
    private var fading = false
    private var fadeLengthMs = 0L

    /** True while two tracks overlap. */
    val isFading: Boolean get() = fading

    /**
     * Runs on every tick of the service. Returns the volume for the main player
     * (1 when no fade is going on). [baseVolume] is the sleep timer's fade, which
     * the service applies to the main player itself.
     */
    fun onTick(seconds: Int, allowed: Boolean, baseVolume: Float = 1f): Float {
        if (fading) return continueFade(baseVolume)
        val item = main.currentMediaItem
        val duration = main.duration
        val fade = seconds * 1_000L
        val possible = allowed && seconds > 0 && item != null && main.hasNextMediaItem() &&
            main.repeatMode != Player.REPEAT_MODE_ONE && !main.isCurrentMediaItemLive &&
            duration != C.TIME_UNSET && duration > fade * 3
        if (!possible) {
            if (preparedFor != null) release()
            return 1f
        }
        crossoverMs = duration - fade
        val remaining = crossoverMs - main.currentPosition
        when {
            // The user sought back or changed track: what was prepared no longer fits.
            remaining > PREPARE_AHEAD_MS || remaining < -MAX_LATE_MS || (preparedFor != null && preparedFor != item) -> release()
            remaining > 0 && preparedFor == null -> prepare(item!!)
            remaining <= 0 && preparedFor == item -> start(fade)
        }
        return if (fading) 0f else 1f
    }

    /** Milliseconds until the overlap should begin, while one is being prepared. */
    fun msToCrossover(): Long? =
        if (preparedFor != null && !fading && main.isPlaying) crossoverMs - main.currentPosition else null

    fun onMainPlayingChanged(playing: Boolean) {
        // The main player briefly stops to load the next track; only a real pause counts.
        if (fading && !playing && !main.playWhenReady) helper?.pause()
        if (fading && playing) helper?.play()
    }

    fun release() {
        helper?.release()
        helper = null
        preparedFor = null
        fading = false
    }

    private fun prepare(item: MediaItem) {
        release()
        preparedFor = item
        helper = ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory())
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                // The main player already holds audio focus.
                /* handleAudioFocus = */ false,
            )
            .build()
            .apply {
                // Same session: equalizer, boost and levelling apply to both.
                if (main.audioSessionId != C.AUDIO_SESSION_ID_UNSET) audioSessionId = main.audioSessionId
                playbackParameters = main.playbackParameters
                skipSilenceEnabled = main.skipSilenceEnabled
                setMediaItem(item, crossoverMs)
                prepare()
            }
    }

    private fun start(fadeMs: Long) {
        val tail = helper ?: return
        if (tail.playbackState != Player.STATE_READY) {
            // Too slow to load: let the tracks change normally instead.
            release()
            return
        }
        fadeLengthMs = fadeMs
        fading = true
        tail.volume = main.volume
        tail.play()
        main.seekToNextMediaItem()
    }

    private fun continueFade(baseVolume: Float): Float {
        val tail = helper
        if (tail == null || tail.playbackState == Player.STATE_ENDED || tail.playerError != null) {
            release()
            return 1f
        }
        val (out, incoming) = gains(tail.currentPosition - crossoverMs, fadeLengthMs)
        tail.volume = out * baseVolume
        if (out <= 0f) {
            release()
            return 1f
        }
        return incoming
    }

    companion object {
        private const val PREPARE_AHEAD_MS = 12_000L
        /** Past this the user has sought beyond the crossover point. */
        private const val MAX_LATE_MS = 1_000L

        /** Equal-power curve: the combined loudness stays level through the overlap. */
        fun gains(elapsedMs: Long, lengthMs: Long): Pair<Float, Float> {
            val t = if (lengthMs <= 0) 1.0 else (elapsedMs.toDouble() / lengthMs).coerceIn(0.0, 1.0)
            if (t >= 1.0) return 0f to 1f
            return kotlin.math.cos(t * Math.PI / 2).toFloat() to kotlin.math.sin(t * Math.PI / 2).toFloat()
        }
    }
}
