package com.backtune.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RestorePage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.backtune.ui.components.bottomOverlayPadding
import com.backtune.BuildConfig
import com.backtune.R
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import com.backtune.ui.viewmodels.MainViewModel
import com.backtune.core.AppLanguageManager
import com.backtune.core.AppLanguage
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.RadioButton
import androidx.compose.material3.AlertDialog
import android.os.Build
import android.app.Activity
import com.backtune.data.DownloadSpeedMode
import com.backtune.data.VideoQualityPref
import com.backtune.ui.theme.ThemeMode
import com.backtune.ui.viewmodels.PlayerViewModel
import com.backtune.ui.viewmodels.SettingsViewModel
import kotlinx.coroutines.launch
import java.util.Locale

private val SKIP_OPTIONS = listOf(5, 10, 15, 30)
private val SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
private val CONCURRENT_OPTIONS = listOf(1, 2, 3)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    mainViewModel: MainViewModel,
    playerViewModel: PlayerViewModel,
    onOpenDiagnostics: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val checkingUpdate by mainViewModel.checkingUpdate.collectAsState()
    val upToDate by mainViewModel.upToDate.collectAsState()
    var showLanguage by remember { mutableStateOf(false) }
    val settings by viewModel.settings.collectAsState()
    val cacheBytes by viewModel.cacheSizeBytes.collectAsState()
    val backupMessage by viewModel.backupMessage.collectAsState()
    val hasMedia by playerViewModel.hasMedia.collectAsState()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    LaunchedEffect(backupMessage) {
        backupMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBackupMessage()
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            viewModel.setCustomDownloadFolder(uri)
            scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.download_folder_updated)) }
        }
    }

    val exportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let(viewModel::exportBackup)
    }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(viewModel::importBackup)
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.padding(bottom = bottomOverlayPadding(hasMedia)),
            )
        },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SettingsGroup(title = stringResource(R.string.settings_appearance)) {
                    val language = remember(showLanguage) { AppLanguageManager.current(context) }
                    SettingsClickRow(
                        title = stringResource(R.string.settings_language),
                        subtitle = stringResource(languageLabel(language)),
                        onClick = { showLanguage = true },
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_dynamic_color),
                            subtitle = stringResource(R.string.settings_dynamic_color_desc),
                            checked = settings.dynamicColor,
                            onCheckedChange = viewModel::setDynamicColor,
                        )
                    }
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_pure_black),
                        subtitle = stringResource(R.string.settings_pure_black_desc),
                        checked = settings.pureBlack,
                        onCheckedChange = viewModel::setPureBlack,
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.settings_listening)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_radio),
                        subtitle = stringResource(R.string.settings_radio_desc),
                        checked = settings.autoplayRadio,
                        onCheckedChange = viewModel::setAutoplayRadio,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_sponsorblock),
                        subtitle = stringResource(R.string.settings_sponsorblock_desc),
                        checked = settings.sponsorBlock,
                        onCheckedChange = viewModel::setSponsorBlock,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_smooth_transitions),
                        subtitle = stringResource(R.string.settings_smooth_transitions_desc),
                        checked = settings.smoothTransitions,
                        onCheckedChange = viewModel::setSmoothTransitions,
                    )
                    CrossfadeSetting(settings.crossfadeSeconds, viewModel::setCrossfadeSeconds)
                    SettingsSwitchRow(
                        title = stringResource(R.string.normalize_volume_label),
                        subtitle = stringResource(R.string.normalize_volume_desc),
                        checked = settings.normalizeVolume,
                        onCheckedChange = viewModel::setNormalizeVolume,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_stream_cache),
                        subtitle = stringResource(R.string.settings_stream_cache_desc),
                        checked = settings.streamCache,
                        onCheckedChange = viewModel::setStreamCache,
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.settings_subscriptions_search)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_feed_notifications),
                        subtitle = stringResource(R.string.settings_feed_notifications_desc),
                        checked = settings.feedNotifications,
                        onCheckedChange = viewModel::setFeedNotifications,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_search_history),
                        subtitle = stringResource(R.string.settings_search_history_desc),
                        checked = settings.saveSearchHistory,
                        onCheckedChange = viewModel::setSaveSearchHistory,
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.prayer_times)) { PrayerSettings(settings, viewModel) }
            }

            item {
                SettingsGroup(title = stringResource(R.string.auto_backup)) { AutoBackupSettings(settings, viewModel) }
            }

            item {
                SettingsGroup(title = stringResource(R.string.blocked_title)) { BlockedSettings(viewModel) }
            }

            item {
                SettingsGroup(title = stringResource(R.string.settings_explore_keywords)) {
                    KeywordsEditor(
                        keywords = settings.exploreKeywords,
                        onAdd = viewModel::addKeyword,
                        onUpdate = viewModel::updateKeyword,
                        onRemove = viewModel::removeKeyword,
                        onMove = viewModel::moveKeyword,
                        onReset = viewModel::resetKeywords,
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.settings_updates_privacy)) {
                    if (mainViewModel.updatesConfigured) {
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_check_updates),
                            subtitle = stringResource(R.string.settings_check_updates_desc),
                            checked = settings.checkForUpdates,
                            onCheckedChange = viewModel::setCheckForUpdates,
                        )
                        SettingsClickRow(
                            title = stringResource(R.string.settings_check_now),
                            subtitle = when {
                                checkingUpdate -> stringResource(R.string.settings_checking)
                                upToDate == true -> stringResource(R.string.settings_up_to_date)
                                else -> stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)
                            },
                            onClick = { mainViewModel.checkForUpdate(manual = true) },
                        )
                    }
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_crash_logs),
                        subtitle = stringResource(R.string.settings_crash_logs_desc),
                        checked = settings.keepCrashLogs,
                        onCheckedChange = viewModel::setKeepCrashLogs,
                    )
                    SettingsClickRow(
                        title = stringResource(R.string.about_title),
                        subtitle = stringResource(R.string.about_subtitle),
                        onClick = onOpenAbout,
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.settings_downloads_storage)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { folderPicker.launch(null) }
                            .padding(vertical = 8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.download_folder), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                settings.customDownloadFolderLabel ?: stringResource(R.string.download_folder_default),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (settings.customDownloadTreeUri != null) {
                            IconButton(
                                onClick = {
                                    viewModel.setCustomDownloadFolder(null)
                                    scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.download_folder_reset)) }
                                }
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.reset_folder))
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Spacer(Modifier.height(10.dp))

                    Text(stringResource(R.string.download_speed_mode), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DownloadSpeedMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.downloadSpeedMode == mode,
                                onClick = { viewModel.setDownloadSpeedMode(mode) },
                                label = { Text(mode.label) },
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.simultaneous_downloads), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CONCURRENT_OPTIONS.forEach { count ->
                            FilterChip(
                                selected = settings.maxConcurrentDownloads == count,
                                onClick = { viewModel.setMaxConcurrentDownloads(count) },
                                label = { Text(stringResource(R.string.at_a_time, count)) },
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    SettingsSwitchRow(
                        title = stringResource(R.string.wifi_only),
                        subtitle = stringResource(R.string.wifi_only_desc),
                        checked = settings.wifiOnlyDownloads,
                        onCheckedChange = viewModel::setWifiOnlyDownloads,
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.settings_playback_audio)) {
                    Text(stringResource(R.string.skip_interval), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SKIP_OPTIONS.forEach { sec ->
                            FilterChip(
                                selected = settings.skipIntervalSeconds == sec,
                                onClick = { viewModel.setSkipIntervalSeconds(sec) },
                                label = { Text("${sec}s") },
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.default_speed), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SPEED_OPTIONS.forEach { speed ->
                            val selected = kotlin.math.abs(settings.defaultPlaybackSpeed - speed) < 0.01f
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setDefaultPlaybackSpeed(speed) },
                                label = { Text("${speed}x") },
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.default_video_quality), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VideoQualityPref.entries.forEach { q ->
                            FilterChip(
                                selected = settings.defaultVideoQuality == q,
                                onClick = { viewModel.setDefaultVideoQuality(q) },
                                label = { Text(q.label) },
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    SettingsSwitchRow(
                        title = stringResource(R.string.remember_resume),
                        subtitle = stringResource(R.string.remember_resume_desc),
                        checked = settings.rememberResumePosition,
                        onCheckedChange = viewModel::setRememberResumePosition,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.default_skip_silence),
                        subtitle = stringResource(R.string.default_skip_silence_desc),
                        checked = settings.defaultSkipSilence,
                        onCheckedChange = viewModel::setDefaultSkipSilence,
                    )
                    SettingsSwitchRow(
                        title = stringResource(R.string.default_volume_boost),
                        subtitle = stringResource(R.string.default_volume_boost_desc),
                        checked = settings.defaultVolumeBoost,
                        onCheckedChange = viewModel::setDefaultVolumeBoost,
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.settings_theme_clipboard)) {
                    Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(stringResource(themeLabel(mode))) },
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    SettingsSwitchRow(
                        title = stringResource(R.string.clipboard_detect),
                        subtitle = stringResource(R.string.clipboard_detect_desc),
                        checked = settings.autoCheckClipboard,
                        onCheckedChange = viewModel::setAutoCheckClipboard,
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.settings_maintenance)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.CleaningServices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.temp_cache), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                formatCacheSize(cacheBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = {
                                viewModel.clearCache()
                                scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.cache_cleared)) }
                            }
                        ) {
                            Text(stringResource(R.string.clear))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { exportPicker.launch("backtune_backup.json") }
                            .padding(vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.export_backup), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                stringResource(R.string.export_backup_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { importPicker.launch(arrayOf("application/json", "*/*")) }
                            .padding(vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.RestorePage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.restore_backup), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                stringResource(R.string.restore_backup_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenDiagnostics)
                            .padding(vertical = 10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.BugReport,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.extraction_diagnostics), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                stringResource(R.string.extraction_diagnostics_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "BackTune v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showLanguage) {
        val activity = context as? Activity
        AlertDialog(
            onDismissRequest = { showLanguage = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column {
                    AppLanguage.entries.forEach { lang ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showLanguage = false
                                    activity?.let { AppLanguageManager.set(it, lang) }
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            RadioButton(
                                selected = AppLanguageManager.current(context) == lang,
                                onClick = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(languageLabel(lang)))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguage = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp)) {
                content()
            }
        }
    }
}

/**
 * Explore keywords: each becomes a chip in Explore, and "All" mixes them.
 * Add, rename, delete and reorder here.
 */
@Composable
private fun KeywordsEditor(
    keywords: List<String>,
    onAdd: (String) -> Unit,
    onUpdate: (Int, String) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onReset: () -> Unit,
) {
    // -1 = adding a new keyword; >= 0 = editing that one.
    var editing by remember { mutableStateOf<Int?>(null) }
    Text(
        stringResource(R.string.settings_explore_keywords_desc),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    keywords.forEachIndexed { index, kw ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                kw,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { editing = index }
                    .padding(vertical = 8.dp),
            )
            IconButton(onClick = { onMove(index, index - 1) }, enabled = index > 0, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.move_up), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onMove(index, index + 1) }, enabled = index < keywords.lastIndex, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.ArrowDownward, contentDescription = stringResource(R.string.move_down), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { editing = index }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit_keyword), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onRemove(index) }, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.delete),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
    if (keywords.isEmpty()) {
        Text(
            stringResource(R.string.keywords_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 6.dp),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
        FilledTonalButton(onClick = { editing = -1 }) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.add_keyword))
        }
        TextButton(onClick = onReset) { Text(stringResource(R.string.reset_defaults)) }
    }

    editing?.let { index ->
        var text by remember(index) { mutableStateOf(keywords.getOrNull(index).orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (index < 0) R.string.add_keyword else R.string.edit_keyword)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.keyword_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (index < 0) onAdd(text) else onUpdate(index, text)
                        editing = null
                    },
                    enabled = text.isNotBlank(),
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SettingsClickRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun themeLabel(mode: com.backtune.ui.theme.ThemeMode) = when (mode) {
    com.backtune.ui.theme.ThemeMode.SYSTEM -> R.string.theme_system
    com.backtune.ui.theme.ThemeMode.DARK -> R.string.theme_dark
    com.backtune.ui.theme.ThemeMode.LIGHT -> R.string.theme_light
}

private fun languageLabel(language: AppLanguage) = when (language) {
    AppLanguage.SYSTEM -> R.string.language_system
    AppLanguage.ENGLISH -> R.string.language_english
    AppLanguage.BENGALI -> R.string.language_bengali
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(Locale.US, "%.1f MB used", mb)
    else String.format(Locale.US, "%d KB used", bytes / 1024L)
}
