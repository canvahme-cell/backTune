package com.backtune.ui.screens

import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAddCheck
import androidx.compose.material3.Badge
import com.backtune.ui.components.bottomOverlayPadding
import com.backtune.ui.viewmodels.LinkPreview
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.backtune.R
import com.backtune.ui.components.SectionHeader
import com.backtune.ui.viewmodels.toTrack
import com.backtune.ui.viewmodels.VideoActionsViewModel
import androidx.compose.material.icons.rounded.Settings
import com.backtune.core.AppError
import com.backtune.core.AppErrorKind
import com.backtune.data.model.TrackEntity
import com.backtune.extraction.Platform
import com.backtune.extraction.UrlNormalizer
import com.backtune.ui.components.AddToPlaylistDialog
import com.backtune.ui.components.ArtworkBox
import com.backtune.ui.components.DownloadQualitySheet
import com.backtune.ui.components.SourceLinkMenuItems
import com.backtune.ui.theme.ThemeMode
import com.backtune.ui.viewmodels.ClipboardCandidate
import com.backtune.ui.viewmodels.HomeViewModel
import com.backtune.ui.viewmodels.PlayRequest
import com.backtune.ui.viewmodels.PlayerViewModel
import com.backtune.ui.viewmodels.PlaylistsViewModel
import com.backtune.ui.viewmodels.TrackFilter
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    playerViewModel: PlayerViewModel,
    playlistsViewModel: PlaylistsViewModel,
    actions: VideoActionsViewModel,
    onOpenPlayer: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenFeed: () -> Unit,
    onOpenForYou: () -> Unit,
) {
    val continueListening by viewModel.continueListening.collectAsState()
    val forYou by viewModel.forYou.collectAsState()
    val forYouLoading by viewModel.forYouLoading.collectAsState()
    val newFromSubs by viewModel.newFromSubscriptions.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadForYou() }
    val uiState by viewModel.uiState.collectAsState()
    val infoMessage by viewModel.infoMessage.collectAsState()
    val tracks by viewModel.filteredTracks.collectAsState()
    val activeFilter by viewModel.filter.collectAsState()
    val playRequest by viewModel.playRequest.collectAsState()
    val queueRequest by viewModel.queueRequest.collectAsState()
    val linkPreview by viewModel.linkPreview.collectAsState()
    val downloadTarget by viewModel.downloadTarget.collectAsState()
    val activeDownloadCount by viewModel.activeDownloadCount.collectAsState()
    val completedFormatsByUrl by viewModel.completedFormatsByUrl.collectAsState()
    val playlists by playlistsViewModel.playlists.collectAsState()
    val clipboardCandidate by viewModel.clipboardCandidate.collectAsState()
    val autoCheckClipboard by viewModel.autoCheckClipboard.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val hasMedia by playerViewModel.hasMedia.collectAsState()
    val currentMediaId by playerViewModel.currentMediaId.collectAsState()

    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val addedToQueueMsg = stringResource(R.string.added_to_queue)
    val playingNextMsg = stringResource(R.string.playing_next_msg)
    val removedMsg = stringResource(R.string.history_removed)
    val undoLabel = stringResource(R.string.undo)
    var playlistTarget by remember { mutableStateOf<TrackEntity?>(null) }

    LaunchedEffect(infoMessage) {
        infoMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearInfoMessage()
        }
    }

    DisposableEffect(lifecycleOwner, autoCheckClipboard) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && autoCheckClipboard) {
                viewModel.checkClipboard(clipboard.getText()?.text)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(queueRequest) {
        queueRequest?.let { req ->
            playerViewModel.setQueue(req.tracks, req.startIndex)
            viewModel.onQueueRequestConsumed()
            onOpenPlayer()
        }
    }

    LaunchedEffect(playRequest) {
        when (val req = playRequest) {
            is PlayRequest.PlayNow -> {
                playerViewModel.playNow(req.track)
                viewModel.onPlayRequestConsumed()
                onOpenPlayer()
            }
            is PlayRequest.PlayNext -> {
                playerViewModel.playNext(req.track)
                viewModel.onPlayRequestConsumed()
                snackbarHostState.showSnackbar(playingNextMsg)
            }
            is PlayRequest.AddToQueue -> {
                playerViewModel.appendTrack(req.track)
                viewModel.onPlayRequestConsumed()
                snackbarHostState.showSnackbar(addedToQueueMsg)
            }
            null -> Unit
        }
    }

    val headerGlow = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val baseBg = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(headerGlow, baseBg, baseBg))),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = {
                SnackbarHost(
                    snackbarHostState,
                    modifier = Modifier.padding(bottom = bottomOverlayPadding(hasMedia)),
                )
            },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.combinedClickable(
                                onClick = {},
                                onLongClick = onOpenDiagnostics,
                            ),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.home_title),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = viewModel::cycleThemeMode) {
                            Icon(
                                imageVector = when (themeMode) {
                                    ThemeMode.DARK -> Icons.Rounded.DarkMode
                                    ThemeMode.LIGHT -> Icons.Rounded.LightMode
                                    ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                },
                                contentDescription = stringResource(R.string.theme_toggle),
                            )
                        }
                        IconButton(onClick = onOpenDownloads) {
                            BadgedBox(
                                badge = {
                                    if (activeDownloadCount > 0) {
                                        Badge { Text("$activeDownloadCount") }
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.Download,
                                    contentDescription = stringResource(R.string.downloads_title),
                                )
                            }
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.nav_settings))
                        }
                    },
                )
            },
            contentWindowInsets = WindowInsets(0),
        ) { scaffoldPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = scaffoldPadding.calculateTopPadding())
                    .imePadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp,
                ),
            ) {
                item {
                    HeroInputCard(
                        input = uiState.input,
                        isExtracting = uiState.isExtracting,
                        error = uiState.error,
                        clipboardCandidate = clipboardCandidate,
                        preview = linkPreview,
                        onInputChange = viewModel::onInputChange,
                        onPasteClick = {
                            clipboard.getText()?.text?.let(viewModel::onInputChange)
                        },
                        onPlayClick = viewModel::submit,
                        onDownloadClick = viewModel::downloadFromInput,
                        onApplyClipboard = viewModel::applyClipboardAndPlay,
                        onDismissClipboard = viewModel::dismissClipboard,
                    )
                    Spacer(Modifier.height(16.dp))
                }

                item {
                    ContinueListeningShelf(continueListening) { viewModel.playTrack(it) }
                    SubscriptionsShelf(newFromSubs, onPlay = { actions.play(it.toTrack()) }, onSeeAll = onOpenFeed)
                    ForYouShelf(
                        items = forYou,
                        loading = forYouLoading,
                        onPlay = { actions.play(it.toTrack()) },
                        onRefresh = { viewModel.loadForYou(force = true) },
                        onSeeAll = onOpenForYou,
                    )
                    PlaylistsShelf(playlists, onOpen = onOpenPlaylists)
                    if (continueListening.isNotEmpty() || forYou.isNotEmpty() || newFromSubs.isNotEmpty() || playlists.isNotEmpty()) {
                        SectionHeader(stringResource(R.string.library_recent))
                    }
                }

                item {
                    FilterChipRow(
                        selected = activeFilter,
                        onSelect = viewModel::setFilter,
                    )
                    Spacer(Modifier.height(8.dp))
                }

                if (tracks.isEmpty()) {
                    item { EmptyState() }
                } else {
                    items(tracks, key = { it.id }) { entity ->
                        SwipeableTrackRow(
                            onSwipeDelete = {
                                viewModel.delete(entity)
                                scope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        message = removedMsg,
                                        actionLabel = undoLabel,
                                        duration = SnackbarDuration.Short,
                                    )
                                    if (result == SnackbarResult.ActionPerformed) viewModel.restore(entity)
                                }
                            },
                            onSwipeQueue = { viewModel.queueTrack(entity) },
                            modifier = Modifier.animateItem(),
                        ) {
                        SlimTrackRow(
                            entity = entity,
                            isCurrent = currentMediaId == entity.id,
                            isBusy = uiState.busyTrackId == entity.id,
                            isDownloaded = completedFormatsByUrl[entity.sourceUrl]?.isNotEmpty() == true,
                            onPlay = { viewModel.playTrack(entity) },
                            onPlayNext = { viewModel.playNextTrack(entity) },
                            onQueue = { viewModel.queueTrack(entity) },
                            onAddToPlaylist = { playlistTarget = entity },
                            onDownload = { viewModel.requestDownloadForTrack(entity) },
                            onToggleSaved = { viewModel.toggleSaved(entity) },
                            onDelete = { viewModel.delete(entity) },
                        )
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            modifier = Modifier.padding(start = 68.dp),
                        )
                    }
                }
            }
        }
    }

    downloadTarget?.let { media ->
        DownloadQualitySheet(
            media = media,
            downloadedLabels = completedFormatsByUrl[media.sourceUrl].orEmpty(),
            onSelectAudio = { stream ->
                viewModel.startAudioDownload(media, stream)
                scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.download_started)) }
            },
            onSelectVideo = { stream ->
                viewModel.startVideoDownload(media, stream)
                scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.download_started)) }
            },
            onDismiss = viewModel::dismissDownloadOptions,
        )
    }

    playlistTarget?.let { target ->
        AddToPlaylistDialog(
            playlists = playlists,
            onSelectPlaylist = { pl ->
                playlistsViewModel.addTrackToPlaylist(pl.id, target, pl.name)
                playlistTarget = null
                scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.added_to_playlist, pl.name)) }
            },
            onCreateAndAdd = { newName ->
                playlistsViewModel.createAndAddTrack(newName, target)
                playlistTarget = null
                scope.launch { snackbarHostState.showSnackbar(ctx.getString(R.string.added_to_playlist, newName)) }
            },
            onDismiss = { playlistTarget = null },
        )
    }
}

@Composable
private fun HeroInputCard(
    input: String,
    isExtracting: Boolean,
    error: AppError?,
    clipboardCandidate: ClipboardCandidate?,
    preview: LinkPreview?,
    onInputChange: (String) -> Unit,
    onPasteClick: () -> Unit,
    onPlayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onApplyClipboard: () -> Unit,
    onDismissClipboard: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                placeholder = {
                    Text(
                        stringResource(R.string.url_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                ),
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (input.isNotEmpty()) {
                            IconButton(onClick = { onInputChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = onPasteClick) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = stringResource(R.string.paste_button))
                        }
                    }
                },
            )

            AnimatedVisibility(visible = clipboardCandidate != null) {
                clipboardCandidate?.let { candidate ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onApplyClipboard),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (candidate.platform == Platform.FACEBOOK) R.string.clipboard_fb_detected
                                    else R.string.clipboard_yt_detected
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(onClick = onDismissClipboard, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.dismiss),
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = preview != null && preview !is LinkPreview.Failed) {
                preview?.let { LinkPreviewCard(it, Modifier.padding(top = 10.dp)) }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPlayClick,
                    enabled = !isExtracting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) {
                    if (isExtracting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.extracting))
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.play_button))
                    }
                }
                FilledTonalButton(
                    onClick = onDownloadClick,
                    enabled = !isExtracting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(44.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.download_button))
                }
            }

            AnimatedVisibility(visible = error != null) {
                error?.let { ErrorBanner(it, Modifier.padding(top = 10.dp)) }
            }
        }
    }
}

/** Thumbnail, title and channel of the link in the input box. */
@Composable
private fun LinkPreviewCard(preview: LinkPreview, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(112.dp)
                    .height(63.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                when (preview) {
                    is LinkPreview.Loading -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                    is LinkPreview.Ready -> {
                        Icon(
                            if (preview.isPlaylist) Icons.AutoMirrored.Rounded.QueueMusic else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                        if (!preview.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = preview.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                        if (preview.durationMs > 0) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color.Black.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp),
                            ) {
                                Text(
                                    formatCompactDuration(preview.durationMs),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    is LinkPreview.Failed -> Unit
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                when (preview) {
                    is LinkPreview.Loading -> Text(
                        stringResource(R.string.preview_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    is LinkPreview.Ready -> {
                        Text(
                            preview.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        val playlistTag = stringResource(R.string.preview_playlist_tag)
                        val sub = buildList {
                            if (preview.isPlaylist) add(playlistTag)
                            if (preview.author.isNotBlank()) add(preview.author)
                        }.joinToString(" • ")
                        if (sub.isNotEmpty()) {
                            Text(
                                sub,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    is LinkPreview.Failed -> Unit
                }
            }
        }
    }
}

/**
 * History row with swipe gestures: swipe left removes it (with Undo),
 * swipe right adds it to the play queue and springs back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableTrackRow(
    onSwipeDelete: () -> Unit,
    onSwipeQueue: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val currentDelete by rememberUpdatedState(onSwipeDelete)
    val currentQueue by rememberUpdatedState(onSwipeQueue)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> {
                    currentDelete()
                    true
                }
                SwipeToDismissBoxValue.StartToEnd -> {
                    currentQueue()
                    false
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        },
        positionalThreshold = { distance -> distance * 0.35f },
    )
    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val isDelete = direction == SwipeToDismissBoxValue.EndToStart
            val isQueue = direction == SwipeToDismissBoxValue.StartToEnd
            val bg = when {
                isDelete -> MaterialTheme.colorScheme.errorContainer
                isQueue -> MaterialTheme.colorScheme.primaryContainer
                else -> Color.Transparent
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isDelete) Arrangement.End else Arrangement.Start,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .padding(horizontal = 20.dp),
            ) {
                if (isQueue) {
                    Icon(
                        Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.swipe_add_to_queue),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                if (isDelete) {
                    Text(
                        stringResource(R.string.swipe_remove),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        },
    ) {
        // Opaque, so the action colour shows only where the row has slid away.
        Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(12.dp)) {
            content()
        }
    }
}

@Composable
private fun FilterChipRow(
    selected: TrackFilter,
    onSelect: (TrackFilter) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        FilterChip(
            selected = selected == TrackFilter.ALL,
            onClick = { onSelect(TrackFilter.ALL) },
            label = { Text(stringResource(R.string.filter_all)) },
        )
        FilterChip(
            selected = selected == TrackFilter.FAVORITES,
            onClick = { onSelect(TrackFilter.FAVORITES) },
            leadingIcon = {
                Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            label = { Text(stringResource(R.string.filter_favorites)) },
        )
        FilterChip(
            selected = selected == TrackFilter.YOUTUBE,
            onClick = { onSelect(TrackFilter.YOUTUBE) },
            label = { Text(stringResource(R.string.filter_youtube)) },
        )
        FilterChip(
            selected = selected == TrackFilter.FACEBOOK,
            onClick = { onSelect(TrackFilter.FACEBOOK) },
            label = { Text(stringResource(R.string.filter_facebook)) },
        )
    }
}

@Composable
private fun SlimTrackRow(
    entity: TrackEntity,
    isCurrent: Boolean,
    isBusy: Boolean,
    isDownloaded: Boolean,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onToggleSaved: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val platform = remember(entity.sourceUrl) { UrlNormalizer.detectPlatform(entity.sourceUrl) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                else Color.Transparent
            )
            .clickable(enabled = !isBusy, onClick = onPlay)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(52.dp)) {
                ArtworkBox(entity.thumbnailUrl, size = 52.dp)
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
                            modifier = Modifier.size(24.dp),
                        )
                    }
                } else if (platform != Platform.UNKNOWN) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (platform == Platform.YOUTUBE) Color(0xFFD92D20) else Color(0xFF1877F2),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(2.dp),
                    ) {
                        Text(
                            text = if (platform == Platform.YOUTUBE) "YT" else "FB",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = entity.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (entity.saved) {
                        Icon(
                            Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = buildTrackSubtitle(entity),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(
                onClick = onDownload,
                enabled = !isBusy,
                modifier = Modifier.size(40.dp),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.download_button),
                        tint = if (isDownloaded) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    enabled = !isBusy,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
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
                            onQueue()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_add_to_playlist)) },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistAddCheck, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (entity.saved) R.string.action_unfavorite else R.string.action_favorite
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (entity.saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                tint = if (entity.saved) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleSaved()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_download_formats)) },
                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDownload()
                        },
                    )
                    SourceLinkMenuItems(entity.sourceUrl, entity.title, onDismiss = { menuExpanded = false })
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.action_remove_history),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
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

        if (entity.resumePositionMs > 3_000L && entity.durationMs > 0L) {
            val progress = (entity.resumePositionMs.toFloat() / entity.durationMs.toFloat()).coerceIn(0f, 1f)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 64.dp, end = 8.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp)),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
    }
}

private fun buildTrackSubtitle(entity: TrackEntity): String = buildString {
    append(entity.author)
    if (entity.durationMs > 0L) {
        append(" • ")
        append(formatCompactDuration(entity.durationMs))
        if (entity.resumePositionMs > 3_000L && entity.resumePositionMs < entity.durationMs - 10_000L) {
            append(" • ")
            append(formatCompactDuration(entity.durationMs - entity.resumePositionMs))
            append(" left")
        }
    }
}

private fun formatCompactDuration(ms: Long): String {
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

@Composable
private fun EmptyState() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
    ) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.empty_state),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorBanner(error: AppError, modifier: Modifier = Modifier) {
    val message = when (error.kind) {
        AppErrorKind.NETWORK -> stringResource(R.string.error_network)
        AppErrorKind.UNSUPPORTED_URL -> stringResource(R.string.error_unsupported)
        AppErrorKind.EXTRACTION_FAILED -> stringResource(R.string.error_extraction)
        AppErrorKind.NO_AUDIO_STREAM -> stringResource(R.string.error_no_stream)
        AppErrorKind.UNKNOWN -> stringResource(R.string.error_unknown)
    }
    val detail = error.message?.takeIf { it.isNotBlank() }
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (detail != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    detail,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
