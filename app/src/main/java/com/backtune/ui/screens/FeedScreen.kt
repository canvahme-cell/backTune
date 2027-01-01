package com.backtune.ui.screens

import androidx.compose.material3.FilterChip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.data.model.FeedItemEntity
import com.backtune.data.model.SubscriptionEntity
import com.backtune.ui.components.ChannelAvatar
import com.backtune.ui.components.VideoMenu
import com.backtune.ui.components.VideoRow
import com.backtune.ui.viewmodels.FeedViewModel
import com.backtune.ui.viewmodels.VideoActionsViewModel
import com.backtune.ui.viewmodels.toTrack
import java.util.Calendar

/** Subscriptions tab: followed channels on top, their newest uploads below. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    viewModel: FeedViewModel,
    actions: VideoActionsViewModel,
    onOpenChannel: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val subscriptions by viewModel.subscriptions.collectAsState()
    val feed by viewModel.feed.collectAsState()
    val refreshing by viewModel.refreshing.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val message by viewModel.message.collectAsState()
    val busyUrl by actions.busyUrl.collectAsState()
    val completed by actions.completedFormatsByUrl.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf<SubscriptionEntity?>(null) }
    val groupNames by viewModel.groups.collectAsState()
    var picked by remember { mutableStateOf<String?>(null) }
    // A group disappears when its last channel leaves it.
    var group by remember(groupNames) { mutableStateOf(picked?.takeIf { it in groupNames }) }
    LaunchedEffect(group) { picked = group }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::import)
    }
    val openImport = { importLauncher.launch(arrayOf("text/*", "application/json", "application/octet-stream")) }

    LaunchedEffect(Unit) { viewModel.refreshIfStale() }
    LaunchedEffect(message) {
        message?.let {
            onMessage(it)
            viewModel.clearMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.nav_subscriptions), fontWeight = FontWeight.Bold) },
            actions = {
                if (busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_channel))
                }
                IconButton(onClick = openImport) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = stringResource(R.string.import_subscriptions))
                }
                IconButton(onClick = viewModel::refresh, enabled = !refreshing && subscriptions.isNotEmpty()) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.refresh))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )

        if (subscriptions.isEmpty()) {
            EmptySubscriptions(onAdd = { showAdd = true }, onImport = openImport)
        } else {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                val inGroup = remember(subscriptions, group) {
                    subscriptions.filter { group == null || it.groupName == group }
                }
                val groups = remember(feed, inGroup) {
                    val ids = inGroup.map { it.channelId }.toSet()
                    groupByAge(feed.filter { it.channelId in ids })
                }
                LazyColumn(contentPadding = listBottomPadding(), modifier = Modifier.fillMaxSize()) {
                    item {
                        if (groupNames.isNotEmpty()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item {
                                    FilterChip(selected = group == null, onClick = { group = null }, label = { Text(stringResource(R.string.filter_all)) })
                                }
                                items(groupNames) { name ->
                                    FilterChip(selected = group == name, onClick = { group = name }, label = { Text(name) })
                                }
                            }
                        }
                        ChannelStrip(inGroup, onOpenChannel, onManage = { manage = it })
                    }
                    if (groups.isEmpty()) {
                        item { EmptyText(stringResource(if (refreshing) R.string.feed_loading else R.string.feed_empty)) }
                    }
                    groups.forEach { (label, items) ->
                        item(key = "h_$label") {
                            Text(
                                stringResource(label),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp),
                            )
                        }
                        items(items, key = { it.videoUrl }) { item ->
                            val track = remember(item.videoUrl) { item.toTrack() }
                            VideoRow(
                                title = item.title,
                                subtitle = item.channelName + " • " + relativeTime(item.publishedAt),
                                thumbnailUrl = item.thumbnailUrl,
                                durationMs = 0L,
                                onClick = { actions.play(track) },
                                isBusy = busyUrl == item.videoUrl,
                                isDownloaded = completed[item.videoUrl]?.isNotEmpty() == true,
                                menu = VideoMenu(
                                    onPlayNext = { actions.playNext(track) },
                                    onQueue = { actions.queue(track) },
                                    onAddToPlaylist = { actions.askAddToPlaylist(track) },
                                    onDownload = { actions.requestDownload(item.videoUrl) },
                                    onOpenChannel = {
                                        subscriptions.firstOrNull { it.channelId == item.channelId }?.let { onOpenChannel(it.url) }
                                    },
                                    sourceUrl = item.videoUrl,
                                ),
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddChannelDialog(
            onAdd = {
                viewModel.addByLink(it)
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }

    manage?.let { sub ->
        AlertDialog(
            onDismissRequest = { manage = null },
            icon = { ChannelAvatar(sub.avatarUrl, 48.dp, sub.name) },
            title = { Text(sub.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.notify_new_videos), modifier = Modifier.weight(1f))
                        var on by remember(sub.channelId) { mutableStateOf(sub.notify) }
                        Switch(checked = on, onCheckedChange = {
                            on = it
                            viewModel.setNotify(sub.channelId, it)
                        })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.auto_download))
                            Text(
                                stringResource(R.string.auto_download_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        var on by remember(sub.channelId) { mutableStateOf(sub.autoDownloadSince > 0) }
                        Switch(checked = on, onCheckedChange = {
                            on = it
                            viewModel.setAutoDownload(sub.channelId, it)
                        })
                    }
                    var name by remember(sub.channelId) { mutableStateOf(sub.groupName) }
                    fun choose(value: String) { name = value }
                    // Saved on closing, so half-typed names never become groups.
                    DisposableEffect(sub.channelId) {
                        onDispose { if (name.trim() != sub.groupName) viewModel.setGroup(sub.channelId, name.trim()) }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = ::choose,
                        label = { Text(stringResource(R.string.channel_group)) },
                        placeholder = { Text(stringResource(R.string.channel_group_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(groupNames) { g ->
                            FilterChip(selected = g == name, onClick = { choose(if (g == name) "" else g) }, label = { Text(g) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onOpenChannel(sub.url)
                    manage = null
                }) { Text(stringResource(R.string.open_channel)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.unsubscribe(sub.channelId)
                    manage = null
                }) { Text(stringResource(R.string.unsubscribe), color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelStrip(
    subscriptions: List<SubscriptionEntity>,
    onOpen: (String) -> Unit,
    onManage: (SubscriptionEntity) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(subscriptions, key = { it.channelId }) { sub ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(68.dp)
                        .combinedClickable(
                            onClick = { onOpen(sub.url) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onManage(sub)
                            },
                        ),
                ) {
                    ChannelAvatar(sub.avatarUrl, 56.dp, sub.name)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        sub.name,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Text(
            stringResource(R.string.channels_long_press_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    }
}

@Composable
private fun EmptySubscriptions(onAdd: () -> Unit, onImport: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize().padding(32.dp),
    ) {
        Icon(
            Icons.Rounded.Subscriptions,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.subscriptions_empty_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.subscriptions_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onImport) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.import_subscriptions))
        }
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(onClick = onAdd) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.add_channel))
        }
        Spacer(Modifier.height(20.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Text(
                stringResource(R.string.takeout_howto),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp),
            )
        }
    }
}

@Composable
private fun AddChannelDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_channel)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("@channel or youtube.com/…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onAdd(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.subscribe)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun groupByAge(feed: List<FeedItemEntity>): List<Pair<Int, List<FeedItemEntity>>> {
    val startOfToday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val day = 24L * 60 * 60 * 1000
    val buckets = linkedMapOf<Int, MutableList<FeedItemEntity>>()
    feed.forEach { item ->
        val label = when {
            item.publishedAt >= startOfToday -> R.string.feed_today
            item.publishedAt >= startOfToday - day -> R.string.feed_yesterday
            item.publishedAt >= startOfToday - 6 * day -> R.string.feed_this_week
            else -> R.string.feed_older
        }
        buckets.getOrPut(label) { mutableListOf() } += item
    }
    return buckets.map { it.key to it.value }
}

/** "3 hours ago" style text using the platform's localized formatter. */
fun relativeTime(timeMs: Long): String =
    android.text.format.DateUtils.getRelativeTimeSpanString(
        timeMs,
        System.currentTimeMillis(),
        android.text.format.DateUtils.MINUTE_IN_MILLIS,
    ).toString()
