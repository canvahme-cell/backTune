package com.backtune.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.ui.viewmodels.AlarmViewModel
import com.backtune.ui.viewmodels.PlayerViewModel
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Huge, high-contrast controls that can be used at a glance. */
@Composable
fun CarModeScreen(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(20.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 40.dp)) {
                Text(
                    state.title.ifBlank { stringResource(R.string.widget_nothing_playing) },
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Text(state.artist, style = MaterialTheme.typography.titleLarge, color = Color.LightGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(20.dp))
                if (state.durationMs > 0 && !state.isLive) {
                    LinearProgressIndicator(
                        progress = { (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                }
            }
            CarButton(
                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                stringResource(if (state.isPlaying) R.string.pause else R.string.play_button),
                size = 168.dp, main = true, onClick = viewModel::togglePlayPause,
            )
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                CarButton(Icons.Rounded.SkipPrevious, stringResource(R.string.previous), 128.dp) { viewModel.previous() }
                CarButton(Icons.Rounded.SkipNext, stringResource(R.string.next), 128.dp) { viewModel.next() }
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                CarButton(Icons.Rounded.FastRewind, stringResource(R.string.skip_back_seconds, state.skipIntervalSeconds), 96.dp) { viewModel.skipBackward() }
                CarButton(Icons.Rounded.FastForward, stringResource(R.string.skip_forward_seconds, state.skipIntervalSeconds), 96.dp) { viewModel.skipForward() }
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(64.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.back), tint = Color.White, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun CarButton(icon: ImageVector, label: String, size: Dp, main: Boolean = false, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (main) Color.White else Color(0xFF2A2A2A),
            contentColor = if (main) Color.Black else Color.White,
        ),
        modifier = Modifier.size(size),
    ) { Icon(icon, contentDescription = label, modifier = Modifier.size(size * 0.6f)) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmScreen(viewModel: AlarmViewModel, onBack: () -> Unit) {
    val config by viewModel.config.collectAsState()
    val choices by viewModel.choices.collectAsState()
    val context = LocalContext.current
    val time = rememberTimePickerState(config.hour, config.minute, DateFormat.is24HourFormat(context))
    LaunchedEffect(Unit) { viewModel.loadChoices() }
    LaunchedEffect(time.hour, time.minute) {
        if (time.hour != config.hour || time.minute != config.minute) {
            viewModel.update { it.copy(hour = time.hour, minute = time.minute) }
        }
    }
    SubScreen(stringResource(R.string.alarm_title), onBack) {
        LazyColumn(contentPadding = listBottomPadding(), modifier = Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.alarm_on), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Switch(
                            checked = config.enabled,
                            enabled = config.track != null,
                            onCheckedChange = { on -> viewModel.update { it.copy(enabled = on) } },
                        )
                    }
                    if (config.track == null) {
                        Text(stringResource(R.string.alarm_pick_first), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!viewModel.canSchedule() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Text(stringResource(R.string.alarm_needs_permission), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName))
                            )
                        }) { Text(stringResource(R.string.allow)) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(time) }
                    Text(stringResource(R.string.alarm_repeat), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DayOfWeek.entries.forEach { day ->
                            FilterChip(
                                selected = day in config.days,
                                onClick = {
                                    viewModel.update { c -> c.copy(days = if (day in c.days) c.days - day else c.days + day) }
                                },
                                label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.getDefault())) },
                            )
                        }
                    }
                    if (config.days.isEmpty()) {
                        Text(stringResource(R.string.alarm_once), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(12.dp))
                    var volume by remember { mutableFloatStateOf(config.volumePercent.toFloat()) }
                    Text(stringResource(R.string.alarm_volume, volume.toInt()), style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = volume,
                        onValueChange = { volume = it },
                        onValueChangeFinished = { viewModel.update { it.copy(volumePercent = volume.toInt()) } },
                        valueRange = 10f..100f,
                    )
                    Text(stringResource(R.string.alarm_offline_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.alarm_sound), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
                }
            }
            // Whatever is chosen stays visible, even if it is in neither list.
            val all = (listOfNotNull(config.track) + choices).distinctBy { it.id }
            if (all.isEmpty()) item { EmptyText(stringResource(R.string.alarm_no_tracks)) }
            items(all, key = { it.id }) { t ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                ) {
                    RadioButton(
                        selected = t.id == config.track?.id,
                        onClick = { viewModel.update { it.copy(track = t) } },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.author, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
