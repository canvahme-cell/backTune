package com.backtune.data.subscriptions

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.backtune.BackTuneApplication
import com.backtune.MainActivity
import com.backtune.R
import com.backtune.data.AppSettingsManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/** Refreshes the Subscriptions feed in the background and announces new uploads. */
class FeedWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun subscriptions(): SubscriptionRepository
        fun settings(): AppSettingsManager
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        val repo = deps.subscriptions()
        if (repo.count() == 0) return Result.success()
        val result = repo.refreshFeed()
        val notifyChannels = repo.notifyEnabledChannelIds()
        val fresh = result.newVideos.filter { it.channelId in notifyChannels }
            // Only uploads from the last two days count as "new".
            .filter { System.currentTimeMillis() - it.publishedAt < 2 * DAY_MS }
        if (fresh.isNotEmpty() && deps.settings().settings.value.feedNotifications) notify(fresh.map { "${it.channelName}: ${it.title}" })
        return Result.success()
    }

    private fun notify(lines: List<String>) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx,
            7,
            Intent(ctx, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_FEED)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = ctx.resources.getQuantityString(R.plurals.feed_new_videos, lines.size, lines.size)
        val style = NotificationCompat.InboxStyle().also { s -> lines.take(6).forEach(s::addLine) }
        val notification = NotificationCompat.Builder(ctx, BackTuneApplication.FEED_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_note)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, notification) }
    }

    companion object {
        private const val WORK_NAME = "feed_refresh"
        private const val NOTIFICATION_ID = 4201
        private const val DAY_MS = 24L * 60 * 60 * 1000

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<FeedWorker>(4, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
