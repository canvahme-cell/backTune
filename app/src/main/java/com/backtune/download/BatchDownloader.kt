package com.backtune.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.backtune.R
import com.backtune.core.AppErrorKind
import com.backtune.core.AppResult
import com.backtune.data.AppSettingsManager
import com.backtune.data.db.ExtrasDao
import com.backtune.data.model.BatchDownloadEntity
import com.backtune.extraction.AudioStreamInfo
import com.backtune.player.StreamResolver
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Downloads many tracks one after another: whole playlists, and new uploads
 * of auto-download channels. The list lives in the database, so it survives
 * the app closing and picks up where it stopped.
 */
@Singleton
class BatchDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ExtrasDao,
    private val downloads: MediaDownloadManager,
    private val settingsManager: AppSettingsManager,
) {
    val pendingCount: Flow<Int> = dao.observeBatchCount()

    /** Queues (link, title) pairs, skipping finished ones. Returns how many were added. */
    suspend fun enqueue(items: List<Pair<String, String>>, wifiOnly: Boolean): Int {
        val have = downloads.downloadedAudioUrls()
        val added = dao.enqueueBatch(
            items.filter { (url, _) -> url.startsWith("http") && url !in have }
                .distinctBy { it.first }
                .map { (url, title) -> BatchDownloadEntity(url, title, wifiOnly) }
        ).count { it != -1L }
        if (added > 0) start(wifiOnly)
        return added
    }

    suspend fun cancelAll() {
        dao.clearBatch()
        WorkManager.getInstance(context).cancelUniqueWork(WORK_ANY)
        WorkManager.getInstance(context).cancelUniqueWork(WORK_WIFI)
    }

    private fun start(wifiOnly: Boolean) {
        val unmetered = wifiOnly || settingsManager.settings.value.wifiOnlyDownloads
        val request = OneTimeWorkRequestBuilder<BatchDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (unmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(androidx.work.workDataOf(BatchDownloadWorker.KEY_UNMETERED to unmetered))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            if (unmetered) WORK_WIFI else WORK_ANY,
            // A running worker re-reads the list after every track; one more queued
            // behind it catches anything added just as it finishes.
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }

    companion object {
        private const val WORK_ANY = "batch_download_any"
        private const val WORK_WIFI = "batch_download_wifi"

        /** AAC/M4A plays everywhere, so prefer it over a slightly better Opus stream. */
        fun pickAudio(streams: List<AudioStreamInfo>): AudioStreamInfo? =
            streams.filter { it.mimeType.contains("mp4", ignoreCase = true) }.maxByOrNull { it.bitrate }
                ?: streams.maxByOrNull { it.bitrate }
    }
}

class BatchDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun extras(): ExtrasDao
        fun resolver(): StreamResolver
        fun downloads(): MediaDownloadManager
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        val dao = deps.extras()
        val onUnmetered = inputData.getBoolean(KEY_UNMETERED, false)
        while (true) {
            val outcome = turn.withLock { processNext(deps, dao, onUnmetered) }
            if (outcome != null) return outcome
        }
    }

    /** Handles one track. Null means carry on with the next. */
    private suspend fun processNext(deps: Deps, dao: ExtrasDao, onUnmetered: Boolean): Result? {
        val item = dao.nextBatch(includeWifiOnly = onUnmetered) ?: return Result.success()
        // Android may refuse foreground status when started in the background;
        // the download then simply runs as ordinary work.
        runCatching { setForeground(foregroundInfo(item.title)) }
        if (item.attempts >= MAX_ATTEMPTS || item.url in deps.downloads().downloadedAudioUrls()) {
            dao.removeBatch(item.url)
            return null
        }
        when (val res = deps.resolver().getMedia(item.url)) {
            is AppResult.Success -> {
                val stream = BatchDownloader.pickAudio(res.value.audioStreams)
                if (stream == null || res.value.isLive) {
                    dao.removeBatch(item.url)
                    return null
                }
                val id = deps.downloads().enqueueAudio(res.value, stream)
                val saved = try {
                    deps.downloads().awaitFinished(id)
                } catch (e: CancellationException) {
                    // Wi-Fi lost or cancelled: don't finish it over mobile data.
                    deps.downloads().cancel(id)
                    throw e
                }
                if (saved) dao.removeBatch(item.url) else dao.bumpBatchAttempts(item.url)
            }
            is AppResult.Failure -> if (res.error.kind == AppErrorKind.NETWORK) {
                dao.bumpBatchAttempts(item.url)
                return Result.retry()
            } else {
                // Removed, private or live: waiting won't help.
                dao.removeBatch(item.url)
            }
        }
        return null
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("")

    private fun foregroundInfo(title: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.batch_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(applicationContext.getString(R.string.batch_downloading))
            .setContentText(title)
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        /** The Wi-Fi and any-network workers may overlap; never let both take one track. */
        private val turn = Mutex()
        const val KEY_UNMETERED = "unmetered"
        private const val MAX_ATTEMPTS = 3
        private const val CHANNEL_ID = "backtune_batch"
        private const val NOTIFICATION_ID = 4301
    }
}
