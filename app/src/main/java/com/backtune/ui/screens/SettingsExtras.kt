package com.backtune.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.data.AppSettings
import com.backtune.player.PRAYER_PLACES
import com.backtune.player.PrayerTimes
import com.backtune.player.label
import com.backtune.ui.viewmodels.SettingsViewModel
import java.time.LocalDate
import java.time.ZoneId

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrossfadeSetting(seconds: Int, onChange: (Int) -> Unit) {
    Label(stringResource(R.string.crossfade))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 3, 6, 9, 12).forEach { s ->
            FilterChip(
                selected = seconds == s,
                onClick = { onChange(s) },
                label = { Text(if (s == 0) stringResource(R.string.off) else stringResource(R.string.seconds_short, s)) },
            )
        }
    }
    Hint(stringResource(R.string.crossfade_desc))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrayerSettings(settings: AppSettings, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.useMyLocation()
    }
    SettingsSwitchRow(
        title = stringResource(R.string.prayer_pause),
        subtitle = stringResource(R.string.prayer_pause_desc),
        checked = settings.prayerPause,
        onCheckedChange = viewModel::setPrayerPause,
    )
    if (!settings.prayerPause) return
    Label(stringResource(R.string.prayer_place))
    if (settings.prayerPlace.isBlank()) Hint(stringResource(R.string.prayer_choose_place))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val mine = stringResource(R.string.prayer_my_location)
        FilterChip(
            selected = settings.prayerPlace.isNotBlank() && PRAYER_PLACES.none { it.name == settings.prayerPlace },
            onClick = { askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
            label = { Text(mine) },
        )
        PRAYER_PLACES.forEach { p ->
            FilterChip(
                selected = settings.prayerPlace == p.name,
                onClick = { viewModel.setPrayerPlace(p.name, p.latitude, p.longitude) },
                label = { Text(p.name) },
            )
        }
    }
    if (settings.prayerPlace.isNotBlank()) {
        val format = remember { android.text.format.DateFormat.getTimeFormat(context) }
        val times = remember(settings) {
            PrayerTimes.forDate(
                LocalDate.now(), settings.prayerLatitude, settings.prayerLongitude, ZoneId.systemDefault(),
                settings.prayerHanafiAsr, settings.prayerOffsetMinutes,
            )
        }
        Label(stringResource(R.string.prayer_today))
        times.forEach { (prayer, time) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(stringResource(prayer.label()), modifier = Modifier.weight(1f))
                Text(format.format(java.util.Date.from(time.toInstant())))
            }
        }
        Hint(stringResource(R.string.prayer_times_note))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.prayer_offset, settings.prayerOffsetMinutes), modifier = Modifier.weight(1f))
            IconButton(onClick = { viewModel.setPrayerOffset(settings.prayerOffsetMinutes - 1) }) {
                Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.prayer_earlier))
            }
            IconButton(onClick = { viewModel.setPrayerOffset(settings.prayerOffsetMinutes + 1) }) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.prayer_later))
            }
        }
        SettingsSwitchRow(
            title = stringResource(R.string.prayer_hanafi),
            subtitle = stringResource(R.string.prayer_hanafi_desc),
            checked = settings.prayerHanafiAsr,
            onCheckedChange = viewModel::setPrayerHanafiAsr,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoBackupSettings(settings: AppSettings, viewModel: SettingsViewModel) {
    Hint(stringResource(R.string.auto_backup_desc))
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0 to R.string.off, 1 to R.string.auto_backup_daily, 7 to R.string.auto_backup_weekly).forEach { (days, label) ->
            FilterChip(
                selected = settings.autoBackupDays == days,
                onClick = { viewModel.setAutoBackupDays(days) },
                label = { Text(stringResource(label)) },
            )
        }
    }
    when {
        settings.autoBackupError -> Text(
            stringResource(R.string.auto_backup_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        settings.lastAutoBackupMs > 0 -> Hint(stringResource(R.string.auto_backup_last, relativeTime(settings.lastAutoBackupMs)))
    }
    TextButton(onClick = viewModel::backupNow) { Text(stringResource(R.string.auto_backup_now)) }
}

@Composable
fun BlockedSettings(viewModel: SettingsViewModel) {
    val blocked by viewModel.blocked.collectAsState(emptyList())
    if (blocked.isEmpty()) {
        Hint(stringResource(R.string.blocked_empty))
        return
    }
    Column {
        blocked.forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(b.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Hint(stringResource(if (b.key.startsWith("channel:")) R.string.blocked_channel else R.string.blocked_video))
                }
                TextButton(onClick = { viewModel.unblock(b.key) }) { Text(stringResource(R.string.unblock)) }
            }
        }
    }
}
