package com.backtune.ui.viewmodels

import com.backtune.R
import com.backtune.player.StreamCache

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.core.DispatcherProvider
import com.backtune.data.AppSettings
import com.backtune.data.AppSettingsManager
import com.backtune.data.BackupManager
import com.backtune.data.DownloadSpeedMode
import com.backtune.data.VideoQualityPref
import com.backtune.player.AudioEnhancementManager
import com.backtune.ui.theme.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsManager: AppSettingsManager,
    private val audioEnhancementManager: AudioEnhancementManager,
    private val backupManager: BackupManager,
    private val dispatchers: DispatcherProvider,
    private val streamCache: StreamCache,
    private val autoBackup: com.backtune.data.AutoBackup,
    private val contentFilter: com.backtune.data.ContentFilter,
    private val subscriptionDao: com.backtune.data.db.SubscriptionDao,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsManager.settings

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage.asStateFlow()

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val size = withContext(dispatchers.io) {
                directorySize(context.cacheDir)
            }
            _cacheSizeBytes.value = size
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            withContext(dispatchers.io) {
                context.cacheDir.listFiles()?.forEach { child ->
                    // The stream cache is open in the player; clear it through its API.
                    if (!child.name.startsWith("dl_") && child.name != StreamCache.DIR_NAME) {
                        child.deleteRecursively()
                    }
                }
                streamCache.clear()
            }
            refreshCacheSize()
        }
    }

    private fun directorySize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { directorySize(it) } ?: 0L
    }

    fun setThemeMode(mode: ThemeMode) = settingsManager.setThemeMode(mode)
    fun setCustomDownloadFolder(uri: Uri?) = settingsManager.setCustomDownloadFolder(uri)
    fun setDownloadSpeedMode(mode: DownloadSpeedMode) = settingsManager.setDownloadSpeedMode(mode)
    fun setWifiOnlyDownloads(enabled: Boolean) = settingsManager.setWifiOnlyDownloads(enabled)
    fun setMaxConcurrentDownloads(count: Int) = settingsManager.setMaxConcurrentDownloads(count)
    fun setSkipIntervalSeconds(seconds: Int) = settingsManager.setSkipIntervalSeconds(seconds)
    fun setDefaultPlaybackSpeed(speed: Float) = settingsManager.setDefaultPlaybackSpeed(speed)
    fun setDefaultVideoQuality(quality: VideoQualityPref) = settingsManager.setDefaultVideoQuality(quality)
    fun setRememberResumePosition(enabled: Boolean) = settingsManager.setRememberResumePosition(enabled)

    fun setDefaultSkipSilence(enabled: Boolean) {
        settingsManager.setDefaultSkipSilence(enabled)
        audioEnhancementManager.setSkipSilence(enabled)
    }

    fun setDefaultVolumeBoost(enabled: Boolean) {
        settingsManager.setDefaultVolumeBoost(enabled)
        audioEnhancementManager.setVolumeBoost(enabled)
    }

    fun setAutoCheckClipboard(enabled: Boolean) = settingsManager.setAutoCheckClipboard(enabled)
    fun setDynamicColor(enabled: Boolean) = settingsManager.setDynamicColor(enabled)
    fun setPureBlack(enabled: Boolean) = settingsManager.setPureBlack(enabled)
    fun setAutoplayRadio(enabled: Boolean) = settingsManager.setAutoplayRadio(enabled)
    fun setSponsorBlock(enabled: Boolean) = settingsManager.setSponsorBlock(enabled)
    fun setSmoothTransitions(enabled: Boolean) = settingsManager.setSmoothTransitions(enabled)
    fun setNormalizeVolume(enabled: Boolean) = settingsManager.setNormalizeVolume(enabled)
    fun setStreamCache(enabled: Boolean) = settingsManager.setStreamCache(enabled)
    fun setKeepCrashLogs(enabled: Boolean) = settingsManager.setKeepCrashLogs(enabled)
    fun setCheckForUpdates(enabled: Boolean) = settingsManager.setCheckForUpdates(enabled)
    fun setFeedNotifications(enabled: Boolean) = settingsManager.setFeedNotifications(enabled)

    fun setCrossfadeSeconds(seconds: Int) = settingsManager.setCrossfadeSeconds(seconds)

    // ---- Prayer times ----
    fun setPrayerPause(enabled: Boolean) = settingsManager.setPrayerPause(enabled)
    fun setPrayerHanafiAsr(enabled: Boolean) = settingsManager.setPrayerHanafiAsr(enabled)
    fun setPrayerOffset(minutes: Int) = settingsManager.setPrayerOffsetMinutes(minutes.coerceIn(-15, 15))
    fun setPrayerPlace(name: String, latitude: Double, longitude: Double) =
        settingsManager.setPrayerPlace(name, latitude, longitude)

    /** Uses the phone's last known rough location. Call only with permission granted. */
    @android.annotation.SuppressLint("MissingPermission")
    fun useMyLocation() {
        val manager = context.getSystemService(android.location.LocationManager::class.java)
        val name = context.getString(R.string.prayer_my_location)
        val last = runCatching {
            manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
        }.getOrNull()
        if (last != null) {
            setPrayerPlace(name, last.latitude, last.longitude)
            return
        }
        val provider = android.location.LocationManager.NETWORK_PROVIDER
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && manager.isProviderEnabled(provider)) {
            manager.getCurrentLocation(provider, null, context.mainExecutor) { loc ->
                if (loc != null) setPrayerPlace(name, loc.latitude, loc.longitude)
                else _backupMessage.value = context.getString(R.string.prayer_location_failed)
            }
        } else {
            _backupMessage.value = context.getString(R.string.prayer_location_failed)
        }
    }

    // ---- Automatic backup ----
    fun setAutoBackupDays(days: Int) = autoBackup.setInterval(days)

    fun backupNow() {
        viewModelScope.launch {
            _backupMessage.value = context.getString(
                if (autoBackup.runNow().isSuccess) R.string.auto_backup_done else R.string.auto_backup_failed
            )
        }
    }

    // ---- Blocked channels and videos ----
    val blocked = contentFilter.blocked

    fun unblock(key: String) {
        viewModelScope.launch { contentFilter.unblock(key) }
    }

    // ---- Explore keywords ----
    private fun keywords() = settingsManager.settings.value.exploreKeywords

    fun addKeyword(text: String) = settingsManager.setExploreKeywords(keywords() + text)

    fun updateKeyword(index: Int, text: String) {
        val list = keywords().toMutableList()
        if (index in list.indices) {
            list[index] = text
            settingsManager.setExploreKeywords(list)
        }
    }

    fun removeKeyword(index: Int) {
        val list = keywords().toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            settingsManager.setExploreKeywords(list)
        }
    }

    fun moveKeyword(from: Int, to: Int) {
        val list = keywords().toMutableList()
        if (from in list.indices && to in list.indices) {
            list.add(to, list.removeAt(from))
            settingsManager.setExploreKeywords(list)
        }
    }

    fun resetKeywords() = settingsManager.resetExploreKeywords()
    fun setSaveSearchHistory(enabled: Boolean) {
        settingsManager.setSaveSearchHistory(enabled)
        if (!enabled) viewModelScope.launch { subscriptionDao.clearSearchHistory() }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            backupManager.exportToUri(uri)
                .onSuccess { stats ->
                    _backupMessage.value = context.getString(R.string.backup_exported, stats.tracksImported, stats.playlistsImported, stats.subscriptionsImported)
                }
                .onFailure { err ->
                    _backupMessage.value = context.getString(R.string.backup_export_failed, err.message.orEmpty())
                }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            backupManager.importFromUri(uri)
                .onSuccess { stats ->
                    _backupMessage.value = context.getString(R.string.backup_restored, stats.tracksImported, stats.playlistsImported, stats.subscriptionsImported)
                }
                .onFailure { err ->
                    _backupMessage.value = context.getString(R.string.backup_restore_failed, err.message.orEmpty())
                }
        }
    }

    fun clearBackupMessage() {
        _backupMessage.value = null
    }
}
