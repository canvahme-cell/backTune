package com.backtune

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.backtune.core.CrashLog
import com.backtune.data.AppSettingsManager
import com.backtune.data.subscriptions.FeedWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class BackTuneApplication : Application() {

    @Inject
    lateinit var settingsManager: AppSettingsManager

    @Inject
    lateinit var autoBackup: com.backtune.data.AutoBackup

    @Inject
    lateinit var alarmClock: com.backtune.alarm.AlarmClock

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this) { settingsManager.settings.value.keepCrashLogs }
        createPlaybackChannel()
        createFeedChannel()
        // Cheap no-op when already scheduled; does nothing without subscriptions.
        FeedWorker.schedule(this)
        autoBackup.schedule()
        alarmClock.schedule()
    }

    private fun createFeedChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            FEED_CHANNEL_ID,
            getString(R.string.feed_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = getString(R.string.feed_channel_description) }
        manager.createNotificationChannel(channel)
    }

    private fun createPlaybackChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            PLAYBACK_CHANNEL_ID,
            getString(R.string.playback_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.playback_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "backtune_playback"
        const val FEED_CHANNEL_ID = "backtune_feed"
    }
}
