package com.backtune.ui.screens

import com.backtune.data.ContentFilter
import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.backtune.LocalIsInPipMode
import com.backtune.MainActivity
import com.backtune.R
import com.backtune.core.SourceLinks
import com.backtune.player.EqPreset
import com.backtune.player.SleepTimerState
import com.backtune.ui.components.ArtworkBox
import com.backtune.ui.components.DownloadQualitySheet
import com.backtune.ui.components.SourceLinkMenuItems
import com.backtune.ui.theme.extractAmbientColor
import com.backtune.ui.viewmodels.PlayerViewModel
import com.backtune.ui.viewmodels.QueueItemUi
import kotlinx.coroutines.launch
import java.util.Locale

private val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f)
private val SLEEP_PRESETS_MIN = listOf(10, 15, 30, 45, 60)

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onOpenChannel: (String) -> Unit = {},
    onOpenCarMode: () -> Unit = {},
    onOpenAlarm: () -> Unit = {},
    onNotInterested: (url: String, title: String) -> Unit = { _, _ -> },
    onBlockChannel: (String) -> Unit = {},
) {
    var showBookmarks by remember { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    val abSection by viewModel.abSection.collectAsState()
    val castState by viewModel.castState.collectAsState()
    val rememberedSpeeds by viewModel.rememberedSpeeds.collectAsState()
    val channelUrl by viewModel.channelUrl.collectAsState()
    val normalizeVolume by viewModel.normalizeVolume.collectAsState()
    var showLyrics by remember { mutableStateOf(false) }
    // Pull the artwork down to close the player.
    val dragDown = remember { Animatable(0f) }
    val closeThreshold = with(LocalDensity.current) { 140.dp.toPx() }
    val dragScope = rememberCoroutineScope()
    val state by viewModel.state.collectAsState()
    val sleepTimerState by viewModel.sleepTimerState.collectAsState()
    val skipSilence by viewModel.skipSilenceEnabled.collectAsState()
    val volumeBoost by viewModel.volumeBoostEnabled.collectAsState()
    val eqState by viewModel.equalizerState.collectAsState()
    val liveExoPlayer by viewModel.liveExoPlayer.collectAsState()
    val downloadTarget by viewModel.downloadTarget.collectAsState()
    val isLoadingDownload by viewModel.isLoadingDownloadOptions.collectAsState()
    val completedFormatsByUrl by viewModel.completedFormatsByUrl.collectAsState()
    val isInPip = LocalIsInPipMode.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    if (isInPip && liveExoPlayer != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = liveExoPlayer
                        useController = false
                        keepScreenOn = true
                    }
                },
                update = { view ->
                    if (view.player !== liveExoPlayer) {
                        view.player = liveExoPlayer
                    }
                    view.useController = false
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    var rawAmbient by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(state.artworkUrl) {
        rawAmbient = extractAmbientColor(context, state.artworkUrl)
    }
    val baseBg = MaterialTheme.colorScheme.background
    val targetGlow = rawAmbient?.copy(alpha = 0.28f) ?: baseBg
    val animatedGlow by animateColorAsState(
        targetValue = targetGlow,
        animationSpec = tween(durationMillis = 600),
        label = "ambientGlow",
    )

    var showAudioSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(state.isVideoMode) {
        if (!state.isVideoMode) isFullscreen = false
    }

    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
    }

    DisposableEffect(isFullscreen, isInPip) {
        val activity = context as? Activity
        if (activity != null && isFullscreen && !isInPip) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            val wc = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            wc.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            wc.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val wc = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                wc.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    if (isFullscreen && state.isVideoMode && liveExoPlayer != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = liveExoPlayer
                        useController = true
                        keepScreenOn = true
                    }
                },
                update = { view ->
                    if (view.player !== liveExoPlayer) view.player = liveExoPlayer
                    view.useController = true
                },
                modifier = Modifier.fillMaxSize(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
            ) {
                if (state.availableVideoQualities.isNotEmpty()) {
                    FilledTonalButton(onClick = { showQualitySheet = true }) {
                        Icon(Icons.Rounded.HighQuality, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(state.selectedVideoHeight?.let { "${it}p" } ?: stringResource(R.string.quality))
                    }
                    Spacer(Modifier.width(8.dp))
                }
                IconButton(onClick = { isFullscreen = false }) {
                    Icon(
                        Icons.Rounded.FullscreenExit,
                        contentDescription = stringResource(R.string.exit_fullscreen),
                        tint = Color.White,
                    )
                }
            }
        }
        if (showQualitySheet) {
            VideoQualitySheet(
                qualities = state.availableVideoQualities,
                selectedHeight = state.selectedVideoHeight,
                onSelect = {
                    viewModel.selectVideoQuality(it)
                    showQualitySheet = false
                },
                onDismiss = { showQualitySheet = false },
            )
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(animatedGlow, baseBg, baseBg))),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.now_playing)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = {
                        if (state.isVideoMode) {
                            IconButton(
                                onClick = { (context as? MainActivity)?.enterVideoPip() }
                            ) {
                                Icon(
                                    Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = stringResource(R.string.picture_in_picture),
                                )
                            }
                        }
                        if (state.hasMedia && !state.isVideoMode) {
                            IconButton(onClick = { showLyrics = true }) {
                                Icon(Icons.Rounded.Lyrics, contentDescription = stringResource(R.string.lyrics))
                            }
                        }
                        if (state.chapters.isNotEmpty()) {
                            IconButton(onClick = { showChaptersSheet = true }) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.FormatListBulleted,
                                    contentDescription = stringResource(R.string.chapters),
                                )
                            }
                        }
                        val currentSource = state.sourceUrl
                        if (currentSource != null) {
                            val isDownloaded = completedFormatsByUrl[currentSource]?.isNotEmpty() == true
                            IconButton(
                                onClick = viewModel::requestDownloadForCurrent,
                                enabled = !isLoadingDownload,
                            ) {
                                if (isLoadingDownload) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                        contentDescription = stringResource(R.string.download_button),
                                        tint = if (isDownloaded) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        }
                        if (state.hasMedia) {
                            Box {
                                var linkMenu by remember { mutableStateOf(false) }
                                IconButton(onClick = { linkMenu = true }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
                                }
                                DropdownMenu(expanded = linkMenu, onDismissRequest = { linkMenu = false }) {
                                    val link = SourceLinks.shareable(state.sourceUrl)
                                    PlayerToolMenuItems(
                                        PlayerToolActions(
                                            onBookmarks = { showBookmarks = true },
                                            onAbRepeat = viewModel::markAbPoint.takeIf { !state.isLive && !castState.isCasting },
                                            onCast = if (viewModel.castSupported) ({ showCast = true }) else null,
                                            onCarMode = onOpenCarMode,
                                            onAlarm = {
                                                viewModel.useAsAlarm()
                                                onOpenAlarm()
                                            },
                                            onNotInterested = if (link != null) ({ onNotInterested(link, state.title) }) else null,
                                            onBlockChannel = if (link != null && state.artist.isNotBlank()) ({ onBlockChannel(state.artist) }) else null,
                                        ),
                                        onDismiss = { linkMenu = false },
                                    )
                                    SourceLinkMenuItems(state.sourceUrl, state.title, onDismiss = { linkMenu = false })
                                }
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
        ) { padding ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 24.dp),
            ) {
                if (state.isRecoveringStream || state.isSwitchingVideoMode) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (state.isSwitchingVideoMode) stringResource(R.string.switching_mode)
                        else stringResource(R.string.refreshing_stream),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (state.playbackError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                state.playbackError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = viewModel::retryRecovery) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }

                // Audio <-> Video Mode Toggle (when stream has source URL)
                val isOnlineTrack = state.sourceUrl?.startsWith("http") == true
                if (isOnlineTrack) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SingleChoiceSegmentedButtonRow {
                            SegmentedButton(
                                selected = !state.isVideoMode,
                                onClick = { viewModel.setVideoMode(false) },
                                enabled = !state.isSwitchingVideoMode,
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                icon = {
                                    Icon(Icons.Rounded.Audiotrack, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                            ) {
                                Text(stringResource(R.string.mode_audio))
                            }
                            SegmentedButton(
                                selected = state.isVideoMode,
                                onClick = { viewModel.setVideoMode(true) },
                                enabled = !state.isSwitchingVideoMode,
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                icon = {
                                    Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                            ) {
                                Text(stringResource(R.string.mode_video))
                            }
                        }
                        if (state.isVideoMode && state.availableVideoQualities.isNotEmpty()) {
                            FilledTonalButton(onClick = { showQualitySheet = true }) {
                                Icon(Icons.Rounded.HighQuality, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(state.selectedVideoHeight?.let { "${it}p" } ?: stringResource(R.string.quality))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (state.isVideoMode && liveExoPlayer != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = liveExoPlayer
                                    useController = true
                                    keepScreenOn = true
                                }
                            },
                            update = { view ->
                                if (view.player !== liveExoPlayer) {
                                    view.player = liveExoPlayer
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        IconButton(
                            onClick = { isFullscreen = true },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Fullscreen,
                                contentDescription = stringResource(R.string.fullscreen),
                                tint = Color.White,
                            )
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = state.artworkUrl,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "artwork",
                        modifier = Modifier
                            .graphicsLayer {
                                translationY = dragDown.value
                                val f = 1f - (dragDown.value / (closeThreshold * 4f)).coerceIn(0f, 0.2f)
                                scaleX = f
                                scaleY = f
                            }
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (dragDown.value > closeThreshold) onBack()
                                        dragScope.launch { dragDown.animateTo(0f) }
                                    },
                                    onDragCancel = { dragScope.launch { dragDown.animateTo(0f) } },
                                ) { change, amount ->
                                    change.consume()
                                    dragScope.launch { dragDown.snapTo((dragDown.value + amount).coerceAtLeast(0f)) }
                                }
                            },
                    ) { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(24.dp)),
                        )
                    }
                }

                Spacer(Modifier.weight(1f))
                Text(
                    state.title.ifBlank { "—" },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.artist.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    val channel = channelUrl
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .then(if (channel != null) Modifier.clickable { onOpenChannel(channel) } else Modifier)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            state.artist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (channel != null) {
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.action_open_channel),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                state.currentChapterTitle?.let { chTitle ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.chapter_label, chTitle),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showChaptersSheet = true }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }

                Spacer(Modifier.height(10.dp))

                var dragging by remember { mutableLongStateOf(0L) }
                Slider(
                    value = if (dragging > 0) dragging.toFloat()
                    else state.positionMs.coerceAtMost(state.durationMs).toFloat(),
                    onValueChange = { dragging = it.toLong() },
                    onValueChangeFinished = {
                        viewModel.seekTo(dragging)
                        dragging = 0
                    },
                    valueRange = 0f..(state.durationMs.coerceAtLeast(1L)).toFloat(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        formatTime(dragging.takeIf { it > 0 } ?: state.positionMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (state.isLive) stringResource(R.string.live_badge) else formatTime(state.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.isLive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                abSection?.takeIf { it.mediaId == state.currentMediaId }?.let {
                    AbRepeatBar(it, onMark = viewModel::markAbPoint, onClear = viewModel::clearAb)
                }
                if (castState.isCasting || castState.error != null) {
                    TextButton(onClick = { showCast = true }) {
                        Text(
                            castState.error ?: stringResource(R.string.cast_playing_on, castState.deviceName.orEmpty()),
                            maxLines = 2,
                            color = if (castState.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    IconButton(onClick = viewModel::previous, enabled = state.hasMedia) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.previous),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    IconButton(onClick = { viewModel.skipBackward() }, enabled = state.hasMedia) {
                        val replayIcon = when (state.skipIntervalSeconds) {
                            5 -> Icons.Rounded.Replay5
                            30 -> Icons.Rounded.Replay30
                            else -> Icons.Rounded.Replay10
                        }
                        Icon(
                            replayIcon,
                            contentDescription = stringResource(R.string.skip_back_seconds, state.skipIntervalSeconds),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    FilledIconButton(
                        onClick = viewModel::togglePlayPause,
                        enabled = state.hasMedia,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.size(66.dp),
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) stringResource(R.string.pause) else stringResource(R.string.play_button),
                            modifier = Modifier.size(36.dp),
                        )
                    }
                    IconButton(onClick = { viewModel.skipForward() }, enabled = state.hasMedia) {
                        val forwardIcon = when (state.skipIntervalSeconds) {
                            5 -> Icons.Rounded.Forward5
                            30 -> Icons.Rounded.Forward30
                            else -> Icons.Rounded.Forward10
                        }
                        Icon(
                            forwardIcon,
                            contentDescription = stringResource(R.string.skip_forward_seconds, state.skipIntervalSeconds),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    IconButton(onClick = viewModel::next, enabled = state.hasMedia) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.next),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = viewModel::toggleShuffle, enabled = state.hasMedia) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = stringResource(R.string.shuffle),
                            tint = if (state.shuffleEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // One icon for all sound settings (speed, EQ, bass, boost,
                    // skip silence). Tinted with a dot when anything is changed.
                    val soundTweaked = state.playbackSpeed != 1.0f || eqState.enabled ||
                        volumeBoost || skipSilence
                    ControlIconButton(
                        icon = Icons.Rounded.GraphicEq,
                        contentDescription = stringResource(R.string.player_sound_settings),
                        active = soundTweaked,
                        enabled = state.hasMedia,
                        onClick = { showAudioSheet = true },
                    )

                    ControlIconButton(
                        icon = Icons.Rounded.Bedtime,
                        contentDescription = stringResource(R.string.player_sleep_timer),
                        active = sleepTimerState != SleepTimerState.Off,
                        onClick = { showSleepSheet = true },
                    )

                    ControlIconButton(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = stringResource(R.string.player_queue),
                        active = false,
                        enabled = state.queue.isNotEmpty(),
                        onClick = { showQueueSheet = true },
                    )

                    IconButton(onClick = viewModel::cycleRepeatMode, enabled = state.hasMedia) {
                        Icon(
                            imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = stringResource(R.string.repeat),
                            tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }

    if (showAudioSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    stringResource(R.string.speed_label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SPEED_OPTIONS.forEach { speed ->
                        val selected = kotlin.math.abs(state.playbackSpeed - speed) < 0.01f
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setPlaybackSpeed(speed) },
                            label = { Text("${formatSpeed(speed)}x") },
                        )
                    }
                }

                if (state.artist.isNotBlank() && !state.isLive) {
                    Spacer(Modifier.height(8.dp))
                    val own = rememberedSpeeds[ContentFilter.normalise(state.artist)]
                    AudioToggleRow(
                        title = stringResource(R.string.channel_speed),
                        subtitle = stringResource(R.string.channel_speed_desc, state.artist),
                        checked = own != null,
                        onToggle = { viewModel.setRememberSpeed(state.artist, own == null) },
                    )
                }

                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))

                AudioToggleRow(
                    title = stringResource(R.string.skip_silence_label),
                    subtitle = stringResource(R.string.skip_silence_desc),
                    checked = skipSilence,
                    onToggle = viewModel::toggleSkipSilence,
                )
                Spacer(Modifier.height(8.dp))
                AudioToggleRow(
                    title = stringResource(R.string.normalize_volume_label),
                    subtitle = stringResource(R.string.normalize_volume_desc),
                    checked = normalizeVolume,
                    onToggle = viewModel::toggleNormalizeVolume,
                )
                AudioToggleRow(
                    title = stringResource(R.string.volume_boost_label),
                    subtitle = stringResource(R.string.volume_boost_desc),
                    checked = volumeBoost,
                    onToggle = viewModel::toggleVolumeBoost,
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.equalizer_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Switch(
                        checked = eqState.enabled,
                        onCheckedChange = viewModel::setEqEnabled,
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EqPreset.entries.filter { it != EqPreset.CUSTOM }.forEach { preset ->
                        FilterChip(
                            selected = eqState.preset == preset,
                            onClick = { viewModel.selectEqPreset(preset) },
                            label = { Text(preset.label) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                eqState.bandLevelsMb.forEachIndexed { idx, levelMb ->
                    val label = eqState.bandLabelsHz.getOrElse(idx) { "B${idx + 1}" }
                    val db = levelMb / 100f
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                        Slider(
                            value = levelMb.toFloat(),
                            onValueChange = { viewModel.setEqBandLevel(idx, it.toInt()) },
                            valueRange = eqState.minLevelMb.toFloat()..eqState.maxLevelMb.toFloat(),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            String.format(Locale.US, "%+.0fdB", db),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.width(44.dp),
                            textAlign = TextAlign.End,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.bass), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                    Slider(
                        value = eqState.bassBoostStrength.toFloat(),
                        onValueChange = { viewModel.setBassBoost(it.toInt()) },
                        valueRange = 0f..1000f,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${eqState.bassBoostStrength / 10}%",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(44.dp),
                        textAlign = TextAlign.End,
                    )
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showBookmarks) BookmarksSheet(viewModel, onDismiss = { showBookmarks = false })
    if (showCast) CastSheet(viewModel, onDismiss = { showCast = false })

    if (showLyrics) {
        LyricsSheet(
            viewModel = viewModel,
            positionMs = state.positionMs,
            onDismiss = { showLyrics = false },
        )
    }

    if (showSleepSheet) {
        ModalBottomSheet(onDismissRequest = { showSleepSheet = false }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            stringResource(R.string.sleep_timer_label),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        // The button is icon-only now, so the remaining time lives here.
                        when (val timer = sleepTimerState) {
                            is SleepTimerState.Countdown -> Text(
                                stringResource(R.string.sleep_timer_remaining, formatTime(timer.remainingMs)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            SleepTimerState.EndOfTrack -> Text(
                                stringResource(R.string.sleep_timer_end_of_track_active),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            SleepTimerState.Off -> Unit
                        }
                    }
                    if (sleepTimerState != SleepTimerState.Off) {
                        TextButton(onClick = {
                            viewModel.cancelSleepTimer()
                            showSleepSheet = false
                        }) {
                            Text(stringResource(R.string.sleep_timer_off))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SLEEP_PRESETS_MIN.forEach { mins ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                viewModel.startSleepTimer(mins)
                                showSleepSheet = false
                            },
                            label = { Text(stringResource(R.string.minutes_short, mins)) },
                        )
                    }
                    FilterChip(
                        selected = sleepTimerState == SleepTimerState.EndOfTrack,
                        onClick = {
                            viewModel.startSleepTimerEndOfTrack()
                            showSleepSheet = false
                        },
                        label = { Text(stringResource(R.string.sleep_timer_end_of_track)) },
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showChaptersSheet) {
        ModalBottomSheet(onDismissRequest = { showChaptersSheet = false }) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    stringResource(R.string.chapters_count, state.chapters.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                ) {
                    items(state.chapters) { chapter ->
                        val active = state.currentChapterTitle == chapter.title
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.seekTo(chapter.startMs)
                                    showChaptersSheet = false
                                },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Text(
                                    formatTime(chapter.startMs),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.width(56.dp),
                                )
                                Text(
                                    chapter.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${stringResource(R.string.queue_label)} (${state.queue.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (state.queue.size > 1) {
                        TextButton(onClick = viewModel::clearUpcomingQueue) {
                            Text(stringResource(R.string.queue_clear_upcoming))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                ) {
                    items(state.queue, key = { "${it.index}-${it.mediaId}" }) { item ->
                        QueueRow(
                            item = item,
                            canMoveUp = item.index > 0,
                            canMoveDown = item.index < state.queue.lastIndex,
                            onSelect = { viewModel.playQueueIndex(item.index) },
                            onMoveUp = { viewModel.moveQueueItem(item.index, item.index - 1) },
                            onMoveDown = { viewModel.moveQueueItem(item.index, item.index + 1) },
                            onRemove = { viewModel.removeFromQueue(item.index) },
                        )
                    }
                }
            }
        }
    }

    if (showQualitySheet) {
        VideoQualitySheet(
            qualities = state.availableVideoQualities,
            selectedHeight = state.selectedVideoHeight,
            onSelect = {
                viewModel.selectVideoQuality(it)
                showQualitySheet = false
            },
            onDismiss = { showQualitySheet = false },
        )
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
}

@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun VideoQualitySheet(
    qualities: List<com.backtune.extraction.VideoStreamInfo>,
    selectedHeight: Int?,
    onSelect: (com.backtune.extraction.VideoStreamInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
            Text(
                stringResource(R.string.video_quality),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                qualities.forEach { stream ->
                    FilterChip(
                        selected = stream.height == selectedHeight,
                        onClick = { onSelect(stream) },
                        label = { Text(stream.resolution) },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Round, icon-only control; a dot badge marks a setting that is switched on. */
@Composable
private fun ControlIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    BadgedBox(
        badge = {
            if (active) {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.offset(x = (-6).dp, y = 6.dp),
                )
            }
        },
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = if (active) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                contentColor = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        ) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun AudioToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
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
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

// kotlin.OptIn: this file imports androidx.annotation.OptIn for Media3.
@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    item: QueueItemUi,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    var linkMenu by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (item.isCurrent) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onSelect,
                onLongClick = { if (SourceLinks.shareable(item.sourceUrl) != null) linkMenu = true },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            ArtworkBox(item.artworkUrl, size = 44.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title.ifBlank { "—" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.artist.isNotBlank()) {
                    Text(
                        item.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box {
                DropdownMenu(expanded = linkMenu, onDismissRequest = { linkMenu = false }) {
                    SourceLinkMenuItems(item.sourceUrl, item.title, onDismiss = { linkMenu = false })
                }
            }
            if (item.isCurrent) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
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
}

private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) "${speed.toInt()}.0"
    else String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
