package com.backtune.ui.screens

import com.backtune.ui.viewmodels.VideoActionsViewModel
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.rounded.Download
import com.backtune.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.backtune.ui.components.bottomOverlayPadding
import com.backtune.data.model.PlaylistSummary
import com.backtune.data.model.TrackEntity
import com.backtune.ui.components.ArtworkBox
import com.backtune.ui.components.SourceLinkMenuItems
import com.backtune.core.SourceLinks
import com.backtune.ui.viewmodels.PlayerViewModel
import com.backtune.ui.viewmodels.PlaylistsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    viewModel: PlaylistsViewModel,
    playerViewModel: PlayerViewModel,
    actions: VideoActionsViewModel,
    onOpenPlayer: () -> Unit,
) {
    val batchPending by actions.batchPending.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val selectedId by viewModel.selectedPlaylistId.collectAsState()
    val selectedTracks by viewModel.selectedTracks.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val hasMedia by playerViewModel.hasMedia.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PlaylistSummary?>(null) }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatus()
        }
    }

    val selectedSummary = remember(playlists, selectedId) {
        playlists.firstOrNull { it.id == selectedId }
    }

    Scaffold(
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.padding(bottom = bottomOverlayPadding(hasMedia)),
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        selectedSummary?.name ?: stringResource(R.string.library_playlists),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (selectedSummary != null) {
                        IconButton(onClick = { viewModel.selectPlaylist(null) }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (selectedSummary == null) {
                        IconButton(onClick = { showImportDialog = true }) {
                            Icon(Icons.Rounded.Link, contentDescription = stringResource(R.string.import_youtube_playlist))
                        }
                        IconButton(onClick = { showCreateDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.new_playlist))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (selectedSummary == null) {
                if (playlists.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                    ) {
                        Icon(
                            Icons.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            modifier = Modifier.size(56.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.playlists_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(playlists, key = { it.id }) { pl ->
                            PlaylistCard(
                                summary = pl,
                                onOpen = { viewModel.selectPlaylist(pl.id) },
                                onRename = { renameTarget = pl },
                                onDelete = { viewModel.deletePlaylist(pl.id) },
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp,
                    ),
                ) {
                    if (selectedTracks.isNotEmpty()) {
                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val resolved = viewModel.tracksForPlayback(selectedTracks)
                                            if (resolved.isNotEmpty()) {
                                                playerViewModel.playOfflineQueue(resolved, startIndex = 0, shuffle = false)
                                                onOpenPlayer()
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.play_all_count, selectedTracks.size))
                                }
                                FilledTonalButton(
                                    onClick = {
                                        scope.launch {
                                            val resolved = viewModel.tracksForPlayback(selectedTracks)
                                            if (resolved.isNotEmpty()) {
                                                playerViewModel.playOfflineQueue(resolved, startIndex = 0, shuffle = true)
                                                onOpenPlayer()
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.shuffle))
                                }
                                FilledTonalButton(
                                    onClick = { actions.downloadAll(viewModel.tracksForPlayback(selectedTracks)) },
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Download,
                                        contentDescription = stringResource(R.string.download_all),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            if (batchPending > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        pluralStringResource(R.plurals.batch_pending, batchPending, batchPending),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = actions::cancelBatch) { Text(stringResource(R.string.cancel)) }
                                }
                            }
                        }
                    }

                    itemsIndexed(selectedTracks, key = { _, t -> t.id }) { idx, track ->
                        PlaylistTrackRow(
                            track = track,
                            canMoveUp = idx > 0,
                            canMoveDown = idx < selectedTracks.lastIndex,
                            onPlay = {
                                scope.launch {
                                    val resolved = viewModel.tracksForPlayback(selectedTracks)
                                    if (resolved.isNotEmpty()) {
                                        val start = idx.coerceIn(0, resolved.lastIndex)
                                        playerViewModel.playOfflineQueue(resolved, startIndex = start, shuffle = false)
                                        onOpenPlayer()
                                    }
                                }
                            },
                            onMoveUp = { viewModel.moveTrack(idx, idx - 1) },
                            onMoveDown = { viewModel.moveTrack(idx, idx + 1) },
                            onRemove = { viewModel.removeTrackFromSelected(track.id) },
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            modifier = Modifier.padding(start = 60.dp),
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        TextInputDialog(
            title = stringResource(R.string.create_playlist),
            placeholder = stringResource(R.string.playlist_name),
            initialValue = "",
            confirmLabel = stringResource(R.string.create),
            onConfirm = {
                viewModel.createPlaylist(it)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    if (showImportDialog) {
        TextInputDialog(
            title = stringResource(R.string.import_youtube_playlist),
            placeholder = "https://youtube.com/playlist?list=...",
            initialValue = "",
            confirmLabel = stringResource(R.string.import_action),
            onConfirm = {
                viewModel.importYouTubePlaylist(it)
                showImportDialog = false
            },
            onDismiss = { showImportDialog = false },
        )
    }

    renameTarget?.let { target ->
        TextInputDialog(
            title = stringResource(R.string.rename_playlist),
            placeholder = stringResource(R.string.playlist_name),
            initialValue = target.name,
            confirmLabel = stringResource(R.string.save),
            onConfirm = {
                viewModel.renamePlaylist(target.id, it)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }
}

@Composable
private fun PlaylistCard(
    summary: PlaylistSummary,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            ArtworkBox(summary.coverUrl, size = 54.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    summary.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${summary.trackCount} tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rename)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onRename() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistTrackRow(
    track: TrackEntity,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    var linkMenu by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onPlay,
                onLongClick = { if (SourceLinks.shareable(track.sourceUrl) != null) linkMenu = true },
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        ArtworkBox(track.thumbnailUrl, size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.author,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            DropdownMenu(expanded = linkMenu, onDismissRequest = { linkMenu = false }) {
                SourceLinkMenuItems(track.sourceUrl, track.title, onDismiss = { linkMenu = false })
            }
        }
        IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.move_up), modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Rounded.ArrowDownward, contentDescription = stringResource(R.string.move_down), modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.remove), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun TextInputDialog(
    title: String,
    placeholder: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(placeholder) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
