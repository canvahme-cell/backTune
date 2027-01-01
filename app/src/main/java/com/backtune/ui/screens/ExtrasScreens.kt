package com.backtune.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.data.LocalMusicRepository
import com.backtune.data.SmartList
import com.backtune.data.StatsPeriod
import com.backtune.data.model.BookmarkEntity
import com.backtune.player.SimpleTrack
import com.backtune.ui.components.SkeletonRows
import com.backtune.ui.components.VideoMenu
import com.backtune.ui.components.VideoRow
import com.backtune.ui.viewmodels.BookmarksViewModel
import com.backtune.ui.viewmodels.LocalMusicViewModel
import com.backtune.ui.viewmodels.SmartListViewModel
import com.backtune.ui.viewmodels.StatsViewModel
import com.backtune.ui.viewmodels.StorageViewModel
import com.backtune.ui.viewmodels.VideoActionsViewModel
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        content()
    }
}

/** "2 h 15 min" in the app's language. */
@Composable
fun hoursAndMinutes(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) stringResource(R.string.hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
    else stringResource(R.string.minutes_short, minutes.toInt())
}

/** A playable list with play all and shuffle; used by smart lists and phone music. */
@Composable
private fun TrackList(
    tracks: List<SimpleTrack>?,
    emptyText: String,
    currentMediaId: String?,
    actions: VideoActionsViewModel,
) {
    when {
        tracks == null -> SkeletonRows(modifier = Modifier.padding(16.dp))
        tracks.isEmpty() -> EmptyText(emptyText)
        else -> LazyColumn(contentPadding = listBottomPadding(), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { index, t ->
                val online = t.sourceUrl.startsWith("http")
                VideoRow(
                    title = t.title,
                    subtitle = t.author,
                    thumbnailUrl = t.thumbnailUrl,
                    durationMs = t.durationMs,
                    isCurrent = t.id == currentMediaId,
                    onClick = { actions.playAll(tracks, startIndex = index) },
                    menu = VideoMenu(
                        onPlayNext = { actions.playNext(t) },
                        onQueue = { actions.queue(t) },
                        onAddToPlaylist = if (online) ({ actions.askAddToPlaylist(t) }) else null,
                        onDownload = if (online) ({ actions.requestDownload(t.sourceUrl) }) else null,
                        sourceUrl = t.sourceUrl,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun RowScope.PlayActions(tracks: List<SimpleTrack>?, actions: VideoActionsViewModel) {
    if (tracks.isNullOrEmpty()) return
    IconButton(onClick = { actions.playAll(tracks) }) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.play_all))
    }
    IconButton(onClick = { actions.playAll(tracks, shuffle = true) }) {
        Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(R.string.shuffle))
    }
}

fun SmartList.label(): Int = when (this) {
    SmartList.MOST_PLAYED -> R.string.smart_most_played
    SmartList.NOT_HEARD_LATELY -> R.string.smart_not_lately
    SmartList.LONG -> R.string.smart_long
    SmartList.UNFINISHED -> R.string.smart_unfinished
}

@Composable
fun SmartListScreen(viewModel: SmartListViewModel, actions: VideoActionsViewModel, currentMediaId: String?, onBack: () -> Unit) {
    val tracks by viewModel.tracks.collectAsState()
    SubScreen(stringResource(viewModel.list.label()), onBack, actions = { PlayActions(tracks, actions) }) {
        TrackList(tracks, stringResource(R.string.smart_empty), currentMediaId, actions)
    }
}

@Composable
fun LocalMusicScreen(viewModel: LocalMusicViewModel, actions: VideoActionsViewModel, currentMediaId: String?, onBack: () -> Unit) {
    val tracks by viewModel.tracks.collectAsState()
    val query by viewModel.query.collectAsState()
    val allowed by viewModel.hasPermission.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.load() }
    LaunchedEffect(Unit) { viewModel.load() }
    SubScreen(stringResource(R.string.local_music), onBack, actions = { PlayActions(tracks, actions) }) {
        if (!allowed) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            ) {
                Text(stringResource(R.string.local_music_permission), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { ask.launch(LocalMusicRepository.permission) }) { Text(stringResource(R.string.allow)) }
            }
        } else {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = viewModel::setQuery,
                    placeholder = { Text(stringResource(R.string.local_music_search)) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TrackList(tracks, stringResource(R.string.local_music_empty), currentMediaId, actions)
            }
        }
    }
}

@Composable
fun BookmarksScreen(viewModel: BookmarksViewModel, onPlayAt: (SimpleTrack, Long) -> Unit, onBack: () -> Unit) {
    val bookmarks by viewModel.bookmarks.collectAsState()
    var editing by remember { mutableStateOf<BookmarkEntity?>(null) }
    SubScreen(stringResource(R.string.bookmarks), onBack) {
        if (bookmarks.isEmpty()) EmptyText(stringResource(R.string.bookmarks_empty))
        // Grouped by track, the most recently marked track first.
        val groups = remember(bookmarks) { bookmarks.groupBy { it.trackId }.values.map { g -> g.sortedBy { it.positionMs } } }
        LazyColumn(contentPadding = listBottomPadding(), modifier = Modifier.fillMaxSize()) {
            groups.forEach { group ->
                item(key = "t_" + group.first().trackId) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)) {
                        Text(group.first().title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(group.first().author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                items(group, key = { it.id }) { b ->
                    Box(Modifier.padding(horizontal = 12.dp)) {
                        BookmarkLine(
                            bookmark = b,
                            onClick = { viewModel.open(b) { onPlayAt(it, b.positionMs) } },
                            onEdit = { editing = b },
                            onDelete = { viewModel.delete(b.id) },
                        )
                    }
                }
            }
        }
    }
    editing?.let { b ->
        NoteDialog(title = b.title, initial = b.note, onSave = { viewModel.updateNote(b, it); editing = null }) { editing = null }
    }
}

@Composable
fun StatsScreen(viewModel: StatsViewModel, actions: VideoActionsViewModel, onBack: () -> Unit) {
    val stats by viewModel.stats.collectAsState()
    val period by viewModel.period.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    SubScreen(
        stringResource(R.string.stats_title),
        onBack,
        actions = {
            IconButton(onClick = { confirmClear = true }) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.stats_clear))
            }
        },
    ) {
        LazyColumn(contentPadding = listBottomPadding(), modifier = Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatsPeriod.entries.forEach { p ->
                            FilterChip(
                                selected = p == period,
                                onClick = { viewModel.setPeriod(p) },
                                label = {
                                    Text(
                                        stringResource(
                                            when (p) {
                                                StatsPeriod.WEEK -> R.string.stats_week
                                                StatsPeriod.MONTH -> R.string.stats_month
                                                StatsPeriod.ALL -> R.string.stats_all
                                            }
                                        )
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(hoursAndMinutes(stats.totalMs), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Text(
                        pluralStringResource(R.plurals.stats_sessions, stats.sessions, stats.sessions),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (stats.lastWeek.any { it.second > 0 }) {
                        StatsHeading(R.string.stats_last_days)
                        WeekBars(stats.lastWeek.map { (d, ms) -> d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) to ms })
                    }
                }
            }
            if (stats.sessions == 0) item { EmptyText(stringResource(R.string.stats_empty)) }
            if (stats.topAuthors.isNotEmpty()) {
                item { Box(Modifier.padding(horizontal = 16.dp)) { StatsHeading(R.string.stats_top_artists) } }
                itemsIndexed(stats.topAuthors, key = { _, a -> "a_" + a.author }) { i, a ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text("${i + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(28.dp))
                        Text(a.author, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(hoursAndMinutes(a.totalMs), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (stats.topTracks.isNotEmpty()) {
                item { Box(Modifier.padding(horizontal = 16.dp)) { StatsHeading(R.string.stats_top_tracks) } }
                items(stats.topTracks, key = { "t_" + it.trackId }) { t ->
                    val track = remember(t.trackId) {
                        SimpleTrack(
                            t.trackId, t.title, t.author, t.durationMs, t.thumbnailUrl,
                            LocalMusicRepository.uriFor(t.trackId).orEmpty(), "audio/mp4", t.sourceUrl,
                        )
                    }
                    VideoRow(
                        title = t.title,
                        subtitle = pluralStringResource(R.plurals.stats_plays, t.plays, t.plays) + " • " + hoursAndMinutes(t.totalMs),
                        thumbnailUrl = t.thumbnailUrl,
                        durationMs = t.durationMs,
                        onClick = { actions.playAll(listOf(track)) },
                        menu = VideoMenu(onPlayNext = { actions.playNext(track) }, onQueue = { actions.queue(track) }, sourceUrl = t.sourceUrl),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.stats_clear)) },
            text = { Text(stringResource(R.string.stats_clear_body)) },
            confirmButton = {
                TextButton(onClick = { viewModel.clear(); confirmClear = false }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun StatsHeading(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

/** Minutes per day; every bar starts at zero and carries its own number. */
@Composable
private fun WeekBars(days: List<Pair<String, Long>>) {
    val max = days.maxOf { it.second }.coerceAtLeast(1L)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        days.forEach { (day, ms) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Box(Modifier.height(120.dp), contentAlignment = Alignment.BottomCenter) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (ms >= 60_000) Text("${ms / 60_000}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(
                            Modifier
                                .width(24.dp)
                                .height((96f * ms / max).coerceAtLeast(2f).dp)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (ms > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(day, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
    Text(stringResource(R.string.stats_minutes_per_day), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun StorageScreen(viewModel: StorageViewModel, onBack: () -> Unit) {
    val items by viewModel.items.collectAsState()
    val context = LocalContext.current
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf(false) }
    fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0L))
    val list = items.orEmpty()
    val chosen = list.filter { it.download.id in selected }
    SubScreen(
        stringResource(R.string.storage_title),
        onBack,
        actions = {
            if (chosen.isNotEmpty()) {
                TextButton(onClick = { confirm = true }) {
                    Text(
                        stringResource(R.string.storage_delete_selected, size(chosen.sumOf { it.download.totalBytes.coerceAtLeast(0L) })),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    ) {
        if (items != null && list.isEmpty()) EmptyText(stringResource(R.string.storage_empty))
        LazyColumn(contentPadding = listBottomPadding(), modifier = Modifier.fillMaxSize()) {
            if (list.isNotEmpty()) item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(size(list.sumOf { it.download.totalBytes.coerceAtLeast(0L) }), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(pluralStringResource(R.plurals.items_count, list.size, list.size), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val suggested = list.filter { it.suggested }
                    if (suggested.isNotEmpty()) {
                        TextButton(onClick = { selected = suggested.map { it.download.id }.toSet() }) {
                            Text(stringResource(R.string.storage_select_suggested, suggested.size))
                        }
                    }
                }
            }
            items(list, key = { it.download.id }) { item ->
                val on = item.download.id in selected
                fun toggle() { selected = if (on) selected - item.download.id else selected + item.download.id }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { toggle() }.padding(start = 8.dp, end = 16.dp),
                ) {
                    Checkbox(checked = on, onCheckedChange = { toggle() })
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(item.download.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val played = item.lastPlayedAt?.let { stringResource(R.string.storage_last_played, relativeTime(it)) }
                            ?: stringResource(R.string.storage_never_played)
                        Text(
                            size(item.download.totalBytes) + " • " + played,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (item.suggested) {
                            Text(stringResource(R.string.storage_suggested), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(pluralStringResource(R.plurals.storage_confirm, chosen.size, chosen.size)) },
            text = { Text(stringResource(R.string.storage_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(chosen.map { it.download })
                    selected = emptySet()
                    confirm = false
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
