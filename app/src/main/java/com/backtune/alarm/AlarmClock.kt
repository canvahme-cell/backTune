package com.backtune.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.backtune.MainActivity
import com.backtune.player.QueueStore
import com.backtune.player.SavedQueue
import com.backtune.player.SimpleTrack
import com.backtune.service.PlaybackService
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

data class AlarmConfig(
    val enabled: Boolean = false,
    val hour: Int = 5,
    val minute: Int = 0,
    /** Empty means once, at the next occurrence. */
    val days: Set<DayOfWeek> = emptySet(),
    val volumePercent: Int = 60,
    val track: SimpleTrack? = null,
)

/** Wakes the user with a track of their choice at a set time. */
@Singleton
class AlarmClock @Inject constructor(@ApplicationContext private val context: Context) {

    private val prefs = context.getSharedPreferences("backtune_alarm", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(prefs.getString(KEY, null)?.let(::decode) ?: AlarmConfig())
    val config: StateFlow<AlarmConfig> = _config.asStateFlow()

    fun canSchedule(): Boolean {
        val manager = context.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
    }

    fun update(config: AlarmConfig) {
        _config.value = config
        prefs.edit().putString(KEY, encode(config)).apply {
            // Switching the alarm off also ends a snooze.
            if (!config.enabled) remove(KEY_SNOOZE)
        }.apply()
        schedule()
    }

    /** Sets or clears the system alarm to match the saved settings. */
    fun schedule() {
        val c = _config.value
        val next = if (c.enabled && c.track != null) nextTrigger(c, ZonedDateTime.now()).toInstant().toEpochMilli() else null
        // Kept on disk: the app may be restarted while snoozing.
        val snoozed = prefs.getLong(KEY_SNOOZE, 0L).takeIf { it > System.currentTimeMillis() }
        val at = listOfNotNull(next, snoozed).minOrNull()
        if (at != null) set(at)
        else context.getSystemService(AlarmManager::class.java).cancel(ringIntent())
    }

    fun snooze() {
        prefs.edit().putLong(KEY_SNOOZE, System.currentTimeMillis() + SNOOZE_MS).commit()
        schedule()
    }

    /** After ringing: a one-time alarm switches itself off, a repeating one moves on. */
    fun onRang() {
        prefs.edit().remove(KEY_SNOOZE).commit()
        val c = _config.value
        if (c.days.isEmpty()) update(c.copy(enabled = false)) else schedule()
    }

    private fun set(atMs: Long) {
        if (!canSchedule()) return
        val show = PendingIntent.getActivity(
            context, 11, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java)
            .setAlarmClock(AlarmManager.AlarmClockInfo(atMs, show), ringIntent())
    }

    private fun ringIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        10,
        Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val KEY = "config"
        private const val KEY_SNOOZE = "snooze_until"
        private const val SNOOZE_MS = 10 * 60_000L

        fun nextTrigger(c: AlarmConfig, now: ZonedDateTime): ZonedDateTime =
            (0L..7L).map { now.toLocalDate().plusDays(it).atTime(c.hour, c.minute).atZone(now.zone) }
                .first { it.isAfter(now) && (c.days.isEmpty() || it.dayOfWeek in c.days) }

        fun encode(c: AlarmConfig): String = JSONObject().apply {
            put("enabled", c.enabled)
            put("hour", c.hour)
            put("minute", c.minute)
            put("days", JSONArray(c.days.map { it.value }))
            put("volume", c.volumePercent)
            c.track?.let { put("track", QueueStore.encode(SavedQueue(listOf(it), 0, 0L, false, 0))) }
        }.toString()

        fun decode(text: String): AlarmConfig = runCatching {
            val o = JSONObject(text)
            val days = o.optJSONArray("days") ?: JSONArray()
            AlarmConfig(
                enabled = o.optBoolean("enabled"),
                hour = o.optInt("hour", 5),
                minute = o.optInt("minute"),
                days = (0 until days.length()).map { DayOfWeek.of(days.getInt(it)) }.toSet(),
                volumePercent = o.optInt("volume", 60),
                track = o.optString("track").takeIf { it.isNotBlank() }?.let(QueueStore::decode)?.tracks?.firstOrNull(),
            )
        }.getOrDefault(AlarmConfig())
    }
}

/** Fires the alarm, handles its buttons, and sets it again after a restart. */
@AndroidEntryPoint
class AlarmReceiver : BroadcastReceiver() {

    @Inject lateinit var alarmClock: AlarmClock
    @Inject lateinit var ringer: AlarmRinger

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_FIRE -> ContextCompat.startForegroundService(
                context,
                Intent(context, PlaybackService::class.java).setAction(AlarmRinger.ACTION_RING),
            )
            ACTION_STOP -> ringer.stop(context)
            ACTION_SNOOZE -> {
                ringer.stop(context)
                alarmClock.snooze()
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> alarmClock.schedule()
        }
        if (intent.action == ACTION_STOP || intent.action == ACTION_SNOOZE) {
            NotificationManagerCompat.from(context).cancel(AlarmRinger.NOTIFICATION_ID)
        }
    }

    companion object {
        const val ACTION_FIRE = "com.backtune.alarm.FIRE"
        const val ACTION_STOP = "com.backtune.alarm.STOP"
        const val ACTION_SNOOZE = "com.backtune.alarm.SNOOZE"
    }
}
