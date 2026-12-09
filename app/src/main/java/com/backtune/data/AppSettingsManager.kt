package com.backtune.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.backtune.ui.theme.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

enum class DownloadSpeedMode(val label: String) {
    SAFE("Safe (2x)"),
    BALANCED("Balanced (AIMD)"),
    TURBO("Turbo (8x)"),
}

enum class VideoQualityPref(val maxHeight: Int, val label: String) {
    P360(360, "360p"),
    P480(480, "480p"),
    P720(720, "720p HD"),
    P1080(1080, "1080p FHD"),
    HIGHEST(Int.MAX_VALUE, "Highest"),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val pureBlack: Boolean = false,
    val customDownloadTreeUri: String? = null,
    val customDownloadFolderLabel: String? = null,
    val downloadSpeedMode: DownloadSpeedMode = DownloadSpeedMode.BALANCED,
    val wifiOnlyDownloads: Boolean = false,
    val maxConcurrentDownloads: Int = 2,
    val skipIntervalSeconds: Int = 10,
    val defaultPlaybackSpeed: Float = 1.0f,
    val defaultVideoQuality: VideoQualityPref = VideoQualityPref.P720,
    val rememberResumePosition: Boolean = true,
    val defaultSkipSilence: Boolean = false,
    val defaultVolumeBoost: Boolean = false,
    val autoCheckClipboard: Boolean = true,
    /** Append related tracks when the queue runs out. */
    val autoplayRadio: Boolean = true,
    val sponsorBlock: Boolean = false,
    /** Short volume fade out/in around track changes. */
    val smoothTransitions: Boolean = false,
    val normalizeVolume: Boolean = false,
    val streamCache: Boolean = true,
    val keepCrashLogs: Boolean = true,
    val checkForUpdates: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val feedNotifications: Boolean = true,
    val saveSearchHistory: Boolean = true,
    /** Explore chips; "All" mixes them. Editable in Settings. */
    val exploreKeywords: List<String> = DEFAULT_EXPLORE_KEYWORDS,
)

val DEFAULT_EXPLORE_KEYWORDS = listOf(
    "Bangla song",
    "Hindi song",
    "Naat nasheed",
    "Islamic lecture bangla",
    "Lofi music",
    "Workout music",
)

/**
 * App settings backed by Jetpack DataStore. The current value is always
 * available synchronously through [settings]; writes update it at once and
 * persist in the background. Old SharedPreferences values migrate on first run.
 */
@Singleton
class AppSettingsManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store: DataStore<Preferences> = context.settingsDataStore

    // One small local file; read once so callers never see a placeholder.
    private val _settings = MutableStateFlow(runBlocking { load(store.data.first()) })
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(p: Preferences): AppSettings = AppSettings(
        themeMode = enumOf(p[THEME_MODE], ThemeMode.SYSTEM),
        dynamicColor = p[DYNAMIC_COLOR] ?: true,
        pureBlack = p[PURE_BLACK] ?: false,
        customDownloadTreeUri = p[DOWNLOAD_TREE_URI],
        customDownloadFolderLabel = p[DOWNLOAD_FOLDER_LABEL],
        downloadSpeedMode = enumOf(p[SPEED_MODE], DownloadSpeedMode.BALANCED),
        wifiOnlyDownloads = p[WIFI_ONLY] ?: false,
        maxConcurrentDownloads = (p[MAX_CONCURRENT] ?: 2).coerceIn(1, 3),
        skipIntervalSeconds = p[SKIP_SECONDS] ?: 10,
        defaultPlaybackSpeed = (p[DEFAULT_SPEED] ?: 1.0f).coerceIn(0.5f, 2.5f),
        defaultVideoQuality = enumOf(p[DEFAULT_VIDEO_QUALITY], VideoQualityPref.P720),
        rememberResumePosition = p[REMEMBER_RESUME] ?: true,
        defaultSkipSilence = p[SKIP_SILENCE] ?: false,
        defaultVolumeBoost = p[VOLUME_BOOST] ?: false,
        autoCheckClipboard = p[AUTO_CLIPBOARD] ?: true,
        autoplayRadio = p[AUTOPLAY_RADIO] ?: true,
        sponsorBlock = p[SPONSOR_BLOCK] ?: false,
        smoothTransitions = p[SMOOTH_TRANSITIONS] ?: false,
        normalizeVolume = p[NORMALIZE_VOLUME] ?: false,
        streamCache = p[STREAM_CACHE] ?: true,
        keepCrashLogs = p[KEEP_CRASH_LOGS] ?: true,
        checkForUpdates = p[CHECK_UPDATES] ?: true,
        lastUpdateCheckMs = p[LAST_UPDATE_CHECK] ?: 0L,
        feedNotifications = p[FEED_NOTIFICATIONS] ?: true,
        saveSearchHistory = p[SAVE_SEARCH_HISTORY] ?: true,
        exploreKeywords = p[EXPLORE_KEYWORDS]?.let(::decodeKeywords) ?: DEFAULT_EXPLORE_KEYWORDS,
    )

    /** Saves the keyword list (trimmed, no blanks or duplicates, at most 30). */
    fun setExploreKeywords(keywords: List<String>) {
        val clean = keywords.map { it.trim() }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.take(30)
        update({ it.copy(exploreKeywords = clean) }) { it[EXPLORE_KEYWORDS] = encodeKeywords(clean) }
    }

    fun resetExploreKeywords() = setExploreKeywords(DEFAULT_EXPLORE_KEYWORDS)

    private fun encodeKeywords(list: List<String>): String = org.json.JSONArray(list).toString()

    private fun decodeKeywords(raw: String): List<String> = runCatching {
        val arr = org.json.JSONArray(raw)
        (0 until arr.length()).map { arr.getString(it) }
    }.getOrDefault(DEFAULT_EXPLORE_KEYWORDS)

    fun setThemeMode(mode: ThemeMode) =
        update({ it.copy(themeMode = mode) }) { it[THEME_MODE] = mode.name }

    fun cycleThemeMode() {
        val next = when (_settings.value.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.SYSTEM
        }
        setThemeMode(next)
    }

    fun setDynamicColor(enabled: Boolean) =
        update({ it.copy(dynamicColor = enabled) }) { it[DYNAMIC_COLOR] = enabled }

    fun setPureBlack(enabled: Boolean) =
        update({ it.copy(pureBlack = enabled) }) { it[PURE_BLACK] = enabled }

    fun setCustomDownloadFolder(treeUri: Uri?) {
        if (treeUri == null) {
            update({ it.copy(customDownloadTreeUri = null, customDownloadFolderLabel = null) }) {
                it.remove(DOWNLOAD_TREE_URI)
                it.remove(DOWNLOAD_FOLDER_LABEL)
            }
            return
        }
        val label = extractReadableFolderLabel(treeUri)
        val uriStr = treeUri.toString()
        update({ it.copy(customDownloadTreeUri = uriStr, customDownloadFolderLabel = label) }) {
            it[DOWNLOAD_TREE_URI] = uriStr
            it[DOWNLOAD_FOLDER_LABEL] = label
        }
    }

    fun setDownloadSpeedMode(mode: DownloadSpeedMode) =
        update({ it.copy(downloadSpeedMode = mode) }) { it[SPEED_MODE] = mode.name }

    fun setWifiOnlyDownloads(enabled: Boolean) =
        update({ it.copy(wifiOnlyDownloads = enabled) }) { it[WIFI_ONLY] = enabled }

    fun setMaxConcurrentDownloads(count: Int) {
        val clamped = count.coerceIn(1, 3)
        update({ it.copy(maxConcurrentDownloads = clamped) }) { it[MAX_CONCURRENT] = clamped }
    }

    fun setSkipIntervalSeconds(seconds: Int) =
        update({ it.copy(skipIntervalSeconds = seconds) }) { it[SKIP_SECONDS] = seconds }

    fun setDefaultPlaybackSpeed(speed: Float) =
        update({ it.copy(defaultPlaybackSpeed = speed) }) { it[DEFAULT_SPEED] = speed }

    fun setDefaultVideoQuality(quality: VideoQualityPref) =
        update({ it.copy(defaultVideoQuality = quality) }) { it[DEFAULT_VIDEO_QUALITY] = quality.name }

    fun setRememberResumePosition(enabled: Boolean) =
        update({ it.copy(rememberResumePosition = enabled) }) { it[REMEMBER_RESUME] = enabled }

    fun setDefaultSkipSilence(enabled: Boolean) =
        update({ it.copy(defaultSkipSilence = enabled) }) { it[SKIP_SILENCE] = enabled }

    fun setDefaultVolumeBoost(enabled: Boolean) =
        update({ it.copy(defaultVolumeBoost = enabled) }) { it[VOLUME_BOOST] = enabled }

    fun setAutoCheckClipboard(enabled: Boolean) =
        update({ it.copy(autoCheckClipboard = enabled) }) { it[AUTO_CLIPBOARD] = enabled }

    fun setAutoplayRadio(enabled: Boolean) =
        update({ it.copy(autoplayRadio = enabled) }) { it[AUTOPLAY_RADIO] = enabled }

    fun setSponsorBlock(enabled: Boolean) =
        update({ it.copy(sponsorBlock = enabled) }) { it[SPONSOR_BLOCK] = enabled }

    fun setSmoothTransitions(enabled: Boolean) =
        update({ it.copy(smoothTransitions = enabled) }) { it[SMOOTH_TRANSITIONS] = enabled }

    fun setNormalizeVolume(enabled: Boolean) =
        update({ it.copy(normalizeVolume = enabled) }) { it[NORMALIZE_VOLUME] = enabled }

    fun setStreamCache(enabled: Boolean) =
        update({ it.copy(streamCache = enabled) }) { it[STREAM_CACHE] = enabled }

    fun setKeepCrashLogs(enabled: Boolean) =
        update({ it.copy(keepCrashLogs = enabled) }) { it[KEEP_CRASH_LOGS] = enabled }

    fun setCheckForUpdates(enabled: Boolean) =
        update({ it.copy(checkForUpdates = enabled) }) { it[CHECK_UPDATES] = enabled }

    fun setLastUpdateCheck(timeMs: Long) =
        update({ it.copy(lastUpdateCheckMs = timeMs) }) { it[LAST_UPDATE_CHECK] = timeMs }

    fun setFeedNotifications(enabled: Boolean) =
        update({ it.copy(feedNotifications = enabled) }) { it[FEED_NOTIFICATIONS] = enabled }

    fun setSaveSearchHistory(enabled: Boolean) =
        update({ it.copy(saveSearchHistory = enabled) }) { it[SAVE_SEARCH_HISTORY] = enabled }

    private fun update(
        transform: (AppSettings) -> AppSettings,
        persist: (MutablePreferences) -> Unit,
    ) {
        _settings.value = transform(_settings.value)
        scope.launch { store.edit { persist(it) } }
    }

    private fun extractReadableFolderLabel(treeUri: Uri): String {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val afterColon = docId.substringAfter(':', docId)
            afterColon.ifBlank { docId }
        }.getOrElse { treeUri.lastPathSegment ?: "Custom folder" }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val PURE_BLACK = booleanPreferencesKey("pure_black")
        val DOWNLOAD_TREE_URI = stringPreferencesKey("download_tree_uri")
        val DOWNLOAD_FOLDER_LABEL = stringPreferencesKey("download_folder_label")
        val SPEED_MODE = stringPreferencesKey("download_speed_mode")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val SKIP_SECONDS = intPreferencesKey("skip_interval_seconds")
        val DEFAULT_SPEED = floatPreferencesKey("default_playback_speed")
        val DEFAULT_VIDEO_QUALITY = stringPreferencesKey("default_video_quality")
        val REMEMBER_RESUME = booleanPreferencesKey("remember_resume_position")
        val SKIP_SILENCE = booleanPreferencesKey("default_skip_silence")
        val VOLUME_BOOST = booleanPreferencesKey("default_volume_boost")
        val AUTO_CLIPBOARD = booleanPreferencesKey("auto_check_clipboard")
        val AUTOPLAY_RADIO = booleanPreferencesKey("autoplay_radio")
        val SPONSOR_BLOCK = booleanPreferencesKey("sponsor_block")
        val SMOOTH_TRANSITIONS = booleanPreferencesKey("smooth_transitions")
        val NORMALIZE_VOLUME = booleanPreferencesKey("normalize_volume")
        val STREAM_CACHE = booleanPreferencesKey("stream_cache")
        val KEEP_CRASH_LOGS = booleanPreferencesKey("keep_crash_logs")
        val CHECK_UPDATES = booleanPreferencesKey("check_updates")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        val FEED_NOTIFICATIONS = booleanPreferencesKey("feed_notifications")
        val SAVE_SEARCH_HISTORY = booleanPreferencesKey("save_search_history")
        val EXPLORE_KEYWORDS = stringPreferencesKey("explore_keywords")

        inline fun <reified E : Enum<E>> enumOf(raw: String?, default: E): E =
            enumValues<E>().firstOrNull { it.name == raw } ?: default
    }
}

/** Same keys as the old SharedPreferences file, so values carry over. */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "backtune_settings",
    produceMigrations = { ctx -> listOf(SharedPreferencesMigration(ctx, "backtune_prefs")) },
)
