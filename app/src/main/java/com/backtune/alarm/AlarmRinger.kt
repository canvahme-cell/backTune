package com.backtune.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.backtune.MainActivity
import com.backtune.R
import com.backtune.player.ActivePlayerHolder
import com.backtune.player.MediaItemConverter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plays the alarm. If the chosen track can't start (no internet, video gone),
 * the phone's own alarm sound takes over, so the user is always woken.
 */
@Singleton
class AlarmRinger @Inject constructor(
    private val alarmClock: AlarmClock,
    private val playerHolder: ActivePlayerHolder,
) {
    private var fallback: MediaPlayer? = null
    private var watch: Job? = null

    /** True from the moment the alarm fires until it is stopped or gives up. */
    val isRinging: Boolean get() = watch?.isActive == true

    fun ring(service: Service, player: ExoPlayer, scope: CoroutineScope) {
        val config = alarmClock.config.value
        val notification = notification(service, config.track?.title.orEmpty())
        // Android requires this within seconds of a foreground start, before anything has loaded.
        ServiceCompat.startForeground(
            service, FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        // The player's own notification replaces the one above; this one keeps Stop and Snooze.
        service.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
        alarmClock.onRang()

        val audio = service.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val level = (max * config.volumePercent / 100).coerceAtLeast(1)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0) }

        config.track?.let { track ->
            player.setMediaItem(MediaItemConverter.toMediaItem(track))
            player.repeatMode = Player.REPEAT_MODE_ONE
            player.prepare()
            player.play()
        }
        watch?.cancel()
        watch = scope.launch {
            delay(FALLBACK_AFTER_MS)
            // playWhenReady false means the user has already stopped it.
            if (!player.isPlaying && player.playWhenReady) startFallback(service)
            delay(GIVE_UP_AFTER_MS)
            silenceFallback()
        }
    }

    fun stop(context: Context) {
        watch?.cancel()
        silenceFallback()
        playerHolder.player.value?.let {
            it.pause()
            it.repeatMode = Player.REPEAT_MODE_OFF
        }
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    fun silenceFallback() {
        runCatching { fallback?.stop() }
        runCatching { fallback?.release() }
        fallback = null
    }

    private fun startFallback(context: Context) {
        silenceFallback()
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        fallback = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()
    }

    private fun notification(context: Context, title: String): Notification {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.alarm_title),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { setSound(null, null) }
        )
        fun action(name: String, code: Int) = PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, AlarmReceiver::class.java).setAction(name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_note)
            .setContentTitle(context.getString(R.string.alarm_ringing))
            .setContentText(title)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 12, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .addAction(0, context.getString(R.string.alarm_stop), action(AlarmReceiver.ACTION_STOP, 13))
            .addAction(0, context.getString(R.string.alarm_snooze), action(AlarmReceiver.ACTION_SNOOZE, 14))
            .build()
    }

    companion object {
        const val ACTION_RING = "com.backtune.alarm.RING"
        const val NOTIFICATION_ID = 4402
        private const val FOREGROUND_ID = 4401
        private const val CHANNEL_ID = "backtune_alarm"
        private const val FALLBACK_AFTER_MS = 20_000L
        private const val GIVE_UP_AFTER_MS = 10 * 60_000L
    }
}
