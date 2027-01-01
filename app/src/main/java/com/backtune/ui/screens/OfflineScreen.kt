package com.backtune.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.backtune.ui.components.bottomOverlayPadding
import com.backtune.R
import com.backtune.data.model.DownloadEntity
import com.backtune.core.SourceLinks
import com.backtune.data.model.DownloadStatus
import com.backtune.ui.components.ArtworkBox
import com.backtune.ui.components.SourceLinkMenuItems
import com.backtune.ui.viewmodels.DownloadsViewModel
import com.backtune.ui.viewmodels.OfflineFilter
import com.backtune.ui.viewmodels.PlayerViewModel
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineScreen(
    viewModel: DownloadsViewModel,
    playerViewModel: PlayerViewModel,
    onOpenPlayer: () -> Unit,
    onOpenVideoPlayer: (uri: String, title: String, sourceUrl: String) -> Unit,
) {
    val completed by viewModel.filteredCompleted.collectAsState()
    val active by viewModel.activeDownloads.collectAsState()
    val allDownloads by viewModel.allDownloads.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val query by viewModel.query.collectAsState()
    val missingIds by viewModel.missingIds.collectAsState()
    val hasMedia by playerViewModel.hasMedia.collectAsState()
    val currentMediaId by playerViewModel.currentMediaId.collectAsState()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    val completedIds = remember(allDownloads) {
        allDownloads.asSequence()
            .filter { it.status == DownloadStatus.COMPLETED }
            .map { it.id }
            .toSet()
    }

    LaunchedEffect(completedIds) {
        viewModel.verifyFilesExist()
    }

    val offlineAudioCount = remember(allDownloads, missingIds) {
        allDownloads.count { it.status == DownloadStatus.COMPLETED && !it.isVideo && it.id !in missingIds }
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
                title = { Text(stringResource(R.string.offline_title), fontWeight = FontWeight.Bold) },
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = viewModel::onQueryChange,
                    placeholder = { Text(stringResource(R.string.offline_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilterChip(
                        selected = filter == OfflineFilter.ALL,
                        onClick = { viewModel.setFilter(OfflineFilter.ALL) },
                        label = { Text(stringResource(R.string.filter_all)) },
                    )
                    FilterChip(
                        selected = filter == OfflineFilter.AUDIO,
                        onClick = { viewModel.setFilter(OfflineFilter.AUDIO) },
                        leadingIcon = { Icon(Icons.Rounded.Audiotrack, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.audio_formats)) },
                    )
                    FilterChip(
                        selected = filter == OfflineFilter.VIDEO,
                        onClick = { viewModel.setFilter(OfflineFilter.VIDEO) },
                        leadingIcon = { Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.video_formats)) },
                    )
                }
            }

            if (offlineAudioCount > 0 && filter != OfflineFilter.VIDEO) {
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        Button(
                            onClick = {
                                val tracks = viewModel.offlineAudioQueue()
                                if (tracks.isNotEmpty()) {
                                    playerViewModel.playOfflineQueue(tracks, startIndex = 0, shuffle = false)
                                    onOpenPlayer()
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${stringResource(R.string.offline_play_all)} ($offlineAudioCount)")
                        }
                        FilledTonalButton(
                            onClick = {
                                val tracks = viewModel.offlineAudioQueue()
                                if (tracks.isNotEmpty()) {
                                    playerViewModel.playOfflineQueue(tracks, startIndex = 0, shuffle = true)
                                    onOpenPlayer()
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.offline_shuffle))
                        }
                    }
                }
            }

            if (active.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.offline_active_failed),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(active, key = { "active-${it.id}" }) { item ->
                    ActiveDownloadCard(
                        item = item,
                        onCancelOrDelete = {
                            if (item.status == DownloadStatus.FAILED) viewModel.delete(item)
                            else viewModel.cancel(item.id)
                        },
                    )
                }
            }

            if (completed.isEmpty() && active.isEmpty()) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp, horizontal = 24.dp),
                    ) {
                        Icon(
                            Icons.Rounded.DownloadDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            modifier = Modifier.size(56.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.offline_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else if (completed.isNotEmpty()) {
                items(completed, key = { it.id }) { item ->
                    val isMissing = item.id in missingIds
                    val isCurrentAudio = currentMediaId == "offline:${item.id}"
                    OfflineMediaRow(
                        item = item,
                        isMissing = isMissing,
                        isCurrent = isCurrentAudio,
                        onOpen = {
                            if (isMissing) {
                                scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.offline_file_missing)) }
                                return@OfflineMediaRow
                            }
                            if (!item.isVideo) {
                                val tracks = viewModel.offlineAudioQueue()
                                val idx = tracks.indexOfFirst { it.id == "offline:${item.id}" }
                                if (idx >= 0) {
                                    playerViewModel.playOfflineQueue(tracks, startIndex = idx, shuffle = false)
                                    onOpenPlayer()
                                } else {
                                    viewModel.toOfflineTrack(item)?.let {
                                        playerViewModel.playNow(it)
                                        onOpenPlayer()
                                    }
                                }
                            } else {
                                item.fileUri?.let { uri ->
                                    playerViewModel.pauseForVideo()
                                    onOpenVideoPlayer(uri, item.title, item.sourceUrl)
                                }
                            }
                        },
                        onPlayNext = {
                            viewModel.toOfflineTrack(item)?.let { track ->
                                playerViewModel.playNext(track)
                                scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.playing_next_msg)) }
                            }
                        },
                        onAddToQueue = {
                            viewModel.toOfflineTrack(item)?.let { track ->
                                playerViewModel.appendTrack(track)
                                scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.added_to_queue)) }
                            }
                        },
                        onOpenExternal = {
                            item.fileUri?.let { uriStr ->
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(uriStr), if (item.isVideo) "video/mp4" else item.mimeType)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        onDelete = { viewModel.delete(item) },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        modifier = Modifier.padding(start = 64.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActiveDownloadCard(
    item: DownloadEntity,
    onCancelOrDelete: () -> Unit,
) {
    val isFailed = item.status == DownloadStatus.FAILED
    var linkMenu by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isFailed) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        // Long-press for the source link, e.g. to try a failed download elsewhere.
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = {},
                onLongClick = { if (SourceLinks.shareable(item.sourceUrl) != null) linkMenu = true },
            ),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                ArtworkBox(item.thumbnailUrl, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val statusText = when (item.status) {
                        DownloadStatus.QUEUED -> "${item.qualityLabel} • Queued"
                        DownloadStatus.DOWNLOADING -> "${item.qualityLabel} • ${item.progressPercent}%"
                        DownloadStatus.MUXING -> "${item.qualityLabel} • Merging…"
                        DownloadStatus.FAILED -> item.errorMessage ?: stringResource(R.string.download_failed)
                        else -> item.qualityLabel
                    }
                    Text(
                        statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    DropdownMenu(expanded = linkMenu, onDismissRequest = { linkMenu = false }) {
                        SourceLinkMenuItems(item.sourceUrl, item.title, onDismiss = { linkMenu = false })
                    }
                }
                IconButton(onClick = onCancelOrDelete) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel))
                }
            }
            if (!isFailed) {
                LinearProgressIndicator(
                    progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }
        }
    }
}

@Composable
private fun OfflineMediaRow(
    item: DownloadEntity,
    isMissing: Boolean,
    isCurrent: Boolean,
    onOpen: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                else Color.Transparent
            )
            .clickable(onClick = onOpen)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Box(modifier = Modifier.size(50.dp)) {
            ArtworkBox(item.thumbnailUrl, size = 50.dp)
            if (isCurrent) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.55f)),
                ) {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = stringResource(R.string.now_playing_short),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = when {
                        isMissing -> Icons.Rounded.WarningAmber
                        item.isVideo -> Icons.Rounded.Videocam
                        else -> Icons.Rounded.Audiotrack
                    },
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = if (isMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(4.dp))
                val sizeLabel = formatSizeMb(item.totalBytes)
                val sub = if (isMissing) {
                    stringResource(R.string.offline_file_missing)
                } else {
                    listOfNotNull(item.qualityLabel, sizeLabel).joinToString(" • ")
                }
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.more_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                if (!item.isVideo && !isMissing) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_play_next)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onPlayNext()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_add_to_queue)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddToQueue()
                        },
                    )
                }
                if (!isMissing) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.open_external_player)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenExternal()
                        },
                    )
                }
                // The original link stays even when the downloaded file is missing.
                SourceLinkMenuItems(item.sourceUrl, item.title, onDismiss = { menuExpanded = false })
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_file), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    },
                )
            }
        }
    }
}

private fun formatSizeMb(bytes: Long): String? {
    if (bytes <= 0L) return null
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb)
    else String.format(Locale.US, "%d KB", bytes / 1024L)
}
