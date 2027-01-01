package com.backtune.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes a full backup to Download/BackTune every few days and keeps the last
 * five. That folder is the phone's own, so the files outlive an uninstall.
 */
@Singleton
class AutoBackup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backupManager: BackupManager,
    private val settingsManager: AppSettingsManager,
) {
    /** 0 turns it off. */
    fun setInterval(days: Int) {
        settingsManager.setAutoBackupDays(days)
        schedule(ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE)
    }

    fun schedule(policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.KEEP) {
        val days = settingsManager.settings.value.autoBackupDays
        val work = WorkManager.getInstance(context)
        if (days <= 0) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }
        work.enqueueUniquePeriodicWork(
            WORK_NAME,
            policy,
            PeriodicWorkRequestBuilder<AutoBackupWorker>(days.toLong(), TimeUnit.DAYS).build(),
        )
    }

    suspend fun runNow(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val (json, _) = backupManager.buildJson()
            val resolver = context.contentResolver
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.US))
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "$PREFIX$stamp.json")
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, FOLDER)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create the backup file")
            try {
                resolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    ?: error("Could not write the backup file")
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            // Only after the new one is safely in place.
            prune()
        }.onSuccess {
            settingsManager.setLastAutoBackupMs(System.currentTimeMillis())
            settingsManager.setAutoBackupError(false)
        }.onFailure { settingsManager.setAutoBackupError(true) }
    }

    /** Removes this app's older automatic backups; files the user made are never touched. */
    private fun prune() {
        val resolver = context.contentResolver
        val old = resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
            arrayOf("$PREFIX%.json", "$FOLDER%"),
            "${MediaStore.Downloads.DATE_ADDED} DESC, ${MediaStore.Downloads._ID} DESC",
        )?.use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }.orEmpty().drop(KEEP)
        old.forEach { id ->
            runCatching {
                resolver.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null)
            }
        }
    }

    private companion object {
        const val WORK_NAME = "auto_backup"
        const val PREFIX = "BackTune-auto-"
        const val KEEP = 5
        val FOLDER = Environment.DIRECTORY_DOWNLOADS + "/BackTune"
    }
}

class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun autoBackup(): AutoBackup
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        return if (deps.autoBackup().runNow().isSuccess) Result.success() else Result.retry()
    }
}
