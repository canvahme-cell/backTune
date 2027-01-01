package com.backtune.ui

import com.backtune.ui.viewmodels.StorageViewModel
import com.backtune.ui.viewmodels.StatsViewModel
import com.backtune.ui.viewmodels.SmartListViewModel
import com.backtune.ui.viewmodels.LocalMusicViewModel
import com.backtune.ui.viewmodels.BookmarksViewModel
import com.backtune.ui.viewmodels.AlarmViewModel
import com.backtune.ui.screens.StorageScreen
import com.backtune.ui.screens.StatsScreen
import com.backtune.ui.screens.SmartListScreen
import com.backtune.ui.screens.LocalMusicScreen
import com.backtune.ui.screens.CarModeScreen
import com.backtune.ui.screens.BookmarksScreen
import com.backtune.ui.screens.AlarmScreen
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.backtune.R
import com.backtune.ui.components.AddToPlaylistDialog
import com.backtune.ui.components.DownloadQualitySheet
import com.backtune.ui.components.MiniPlayer
import com.backtune.ui.components.bottomOverlayPadding
import com.backtune.ui.screens.AboutScreen
import com.backtune.ui.screens.ChannelScreen
import com.backtune.ui.screens.DiagnosticsScreen
import com.backtune.ui.screens.FeedScreen
import com.backtune.ui.screens.ForYouScreen
import com.backtune.ui.screens.HomeScreen
import com.backtune.ui.screens.LibraryScreen
import com.backtune.ui.screens.OfflineScreen
import com.backtune.ui.screens.PlayerScreen
import com.backtune.ui.screens.PlaylistsScreen
import com.backtune.ui.screens.SearchScreen
import com.backtune.ui.screens.SettingsScreen
import com.backtune.ui.screens.VideoPlayerScreen
import com.backtune.ui.viewmodels.ActionEvent
import com.backtune.ui.viewmodels.ChannelViewModel
import com.backtune.ui.viewmodels.DiagnosticsViewModel
import com.backtune.ui.viewmodels.DownloadsViewModel
import com.backtune.ui.viewmodels.FeedViewModel
import com.backtune.ui.viewmodels.ForYouViewModel
import com.backtune.ui.viewmodels.HomeViewModel
import com.backtune.ui.viewmodels.LibraryViewModel
import com.backtune.ui.viewmodels.MainViewModel
import com.backtune.ui.viewmodels.NavRequest
import com.backtune.ui.viewmodels.PlayerViewModel
import com.backtune.ui.viewmodels.PlaylistsViewModel
import com.backtune.ui.viewmodels.SearchViewModel
import com.backtune.ui.viewmodels.SettingsViewModel
import com.backtune.ui.viewmodels.VideoActionsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val FEED = "feed"
    const val LIBRARY = "library"
    const val PLAYLISTS = "playlists"
    const val OFFLINE = "offline"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val FOR_YOU = "for_you"
    const val BOOKMARKS = "bookmarks"
    const val STATS = "stats"
    const val STORAGE = "storage"
    const val LOCAL = "local_music"
    const val ALARM = "alarm"
    const val CAR = "car"
    const val SMART = "smart?list={list}"

    fun smartRoute(list: String) = "smart?list=$list"
    const val PLAYER = "player"
    const val DIAGNOSTICS = "diagnostics"
    const val CHANNEL = "channel?url={url}"
    const val VIDEO_PLAYER = "video_player?uri={uri}&title={title}&source={source}"

    fun channelRoute(url: String) = "channel?url=${Uri.encode(url)}"

    fun videoPlayerRoute(uri: String, title: String, sourceUrl: String): String =
        "video_player?uri=${Uri.encode(uri)}&title=${Uri.encode(title)}&source=${Uri.encode(sourceUrl)}"
}

private data class Tab(val route: String, val icon: ImageVector, val label: Int)

private val tabs = listOf(
    Tab(Routes.HOME, Icons.Rounded.Home, R.string.nav_home),
    Tab(Routes.SEARCH, Icons.Rounded.Explore, R.string.nav_explore),
    Tab(Routes.FEED, Icons.Rounded.Subscriptions, R.string.nav_subscriptions),
    Tab(Routes.LIBRARY, Icons.AutoMirrored.Rounded.LibraryBooks, R.string.nav_library),
)

/** Screens that belong to a tab; used to highlight it and show the bar. */
private fun tabFor(route: String?): String? = when {
    route == null -> null
    route == Routes.HOME || route == Routes.FOR_YOU -> Routes.HOME
    route == Routes.SEARCH || route.startsWith("channel") -> Routes.SEARCH
    route == Routes.FEED -> Routes.FEED
    route in setOf(
        Routes.LIBRARY, Routes.PLAYLISTS, Routes.OFFLINE, Routes.SETTINGS, Routes.ABOUT,
        Routes.BOOKMARKS, Routes.STATS, Routes.STORAGE, Routes.LOCAL, Routes.ALARM, Routes.SMART,
    ) -> Routes.LIBRARY
    else -> null
}

@Composable
fun BackTuneApp(
    mainViewModel: MainViewModel,
    playerViewModel: PlayerViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val homeViewModel: HomeViewModel = hiltViewModel()
    val searchViewModel: SearchViewModel = hiltViewModel()
    val playlistsViewModel: PlaylistsViewModel = hiltViewModel()
    val downloadsViewModel: DownloadsViewModel = hiltViewModel()
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val actions: VideoActionsViewModel = hiltViewModel()
    val feedViewModel: FeedViewModel = hiltViewModel()
    val libraryViewModel: LibraryViewModel = hiltViewModel()

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val pendingUrl by mainViewModel.pendingUrl.collectAsState()
    val navRequest by mainViewModel.navRequest.collectAsState()
    val update by mainViewModel.update.collectAsState()
    val hasMedia by playerViewModel.hasMedia.collectAsState()
    val currentMediaId by playerViewModel.currentMediaId.collectAsState()
    val activeDownloadCount by homeViewModel.activeDownloadCount.collectAsState()
    val downloadTarget by actions.downloadTarget.collectAsState()
    val playlistTarget by actions.playlistTarget.collectAsState()
    val completed by actions.completedFormatsByUrl.collectAsState()
    val playlists by playlistsViewModel.playlists.collectAsState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentTab = tabFor(currentRoute)
    var showStopConfirm by remember { mutableStateOf(false) }
    val wide = LocalConfiguration.current.screenWidthDp >= 600

    fun navigateTab(route: String) {
        // Entering Explore from the tab bar starts fresh; Back from the
        // player still returns to the results (that path doesn't come here).
        if (route == Routes.SEARCH) searchViewModel.clearSearch()
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openPlayer() = navController.navigate(Routes.PLAYER) { launchSingleTop = true }
    fun openChannel(url: String) = navController.navigate(Routes.channelRoute(url))
    fun message(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    LaunchedEffect(pendingUrl) {
        val url = pendingUrl ?: return@LaunchedEffect
        homeViewModel.prefill(url)
        mainViewModel.clearPendingUrl()
        // Show the shared link's preview on Home, even if the full player
        // was open. Playback itself is left untouched.
        if (navController.currentDestination?.route != Routes.HOME) navigateTab(Routes.HOME)
    }

    LaunchedEffect(navRequest) {
        when (navRequest ?: return@LaunchedEffect) {
            NavRequest.FEED -> navigateTab(Routes.FEED)
            NavRequest.SEARCH -> navigateTab(Routes.SEARCH)
            NavRequest.LIBRARY -> navigateTab(Routes.LIBRARY)
            NavRequest.PASTE_AND_PLAY -> {
                navigateTab(Routes.HOME)
                // Android only lets the focused app read the clipboard.
                delay(500)
                clipboard.getText()?.text?.let {
                    homeViewModel.prefill(it)
                    homeViewModel.submit()
                }
            }
        }
        mainViewModel.clearNavRequest()
    }

    LaunchedEffect(Unit) {
        actions.events.collect { event ->
            when (event) {
                is ActionEvent.PlayNow -> {
                    playerViewModel.playNow(event.track)
                    openPlayer()
                }
                is ActionEvent.PlayQueue -> {
                    playerViewModel.playOfflineQueue(event.tracks, event.startIndex, event.shuffle)
                    openPlayer()
                }
                is ActionEvent.PlayNext -> {
                    playerViewModel.playNext(event.track)
                    message(context.getString(R.string.playing_next_msg))
                }
                is ActionEvent.AddToQueue -> {
                    playerViewModel.appendTrack(event.track)
                    message(context.getString(R.string.added_to_queue))
                }
                is ActionEvent.Message -> message(event.text)
            }
        }
    }

    val showBar = currentTab != null
    val showMiniPlayer = hasMedia &&
        currentRoute != Routes.PLAYER &&
        currentRoute != Routes.CAR &&
        currentRoute?.startsWith("video_player") != true

    Row(Modifier.fillMaxSize()) {
        if (wide && showBar) {
            NavigationRail(modifier = Modifier.statusBarsPadding()) {
                tabs.forEach { tab ->
                    NavigationRailItem(
                        selected = currentTab == tab.route,
                        onClick = { navigateTab(tab.route) },
                        icon = { TabIcon(tab, activeDownloadCount) },
                        label = { Text(stringResource(tab.label), maxLines = 1) },
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxSize()) {
            AppNavHost(
                navController = navController,
                homeViewModel = homeViewModel,
                searchViewModel = searchViewModel,
                playlistsViewModel = playlistsViewModel,
                downloadsViewModel = downloadsViewModel,
                settingsViewModel = settingsViewModel,
                feedViewModel = feedViewModel,
                libraryViewModel = libraryViewModel,
                mainViewModel = mainViewModel,
                playerViewModel = playerViewModel,
                actions = actions,
                currentMediaId = currentMediaId,
                openPlayer = ::openPlayer,
                openChannel = ::openChannel,
                navigateTab = ::navigateTab,
                message = ::message,
            )

            Column(modifier = Modifier.align(Alignment.BottomCenter)) {
                AnimatedVisibility(
                    visible = showMiniPlayer,
                    enter = slideInVertically(initialOffsetY = { it }),
                    exit = slideOutVertically(targetOffsetY = { it }),
                ) {
                    val miniState by playerViewModel.state.collectAsState()
                    MiniPlayer(
                        state = miniState,
                        onTogglePlay = playerViewModel::togglePlayPause,
                        onNext = { playerViewModel.next() },
                        onPrevious = { playerViewModel.previous() },
                        onClose = {
                            if (miniState.isPlaying) showStopConfirm = true else playerViewModel.stopAndClose()
                        },
                        onOpen = ::openPlayer,
                        applyNavBarPadding = !(showBar && !wide),
                    )
                }
                if (showBar && !wide) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab.route,
                                onClick = { navigateTab(tab.route) },
                                icon = { TabIcon(tab, activeDownloadCount) },
                                label = {
                                    Text(stringResource(tab.label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = if (showBar && !wide) {
                            bottomOverlayPadding(hasMedia && showMiniPlayer)
                        } else {
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                                if (showMiniPlayer) 76.dp else 8.dp
                        },
                    ),
            )
        }
    }

    downloadTarget?.let { media ->
        DownloadQualitySheet(
            media = media,
            downloadedLabels = completed[media.sourceUrl].orEmpty(),
            onSelectAudio = { actions.startAudioDownload(media, it) },
            onSelectVideo = { actions.startVideoDownload(media, it) },
            onDismiss = actions::dismissDownload,
        )
    }

    if (playlistTarget != null) {
        AddToPlaylistDialog(
            playlists = playlists,
            onSelectPlaylist = { actions.addToPlaylist(it.id, it.name) },
            onCreateAndAdd = actions::createPlaylistAndAdd,
            onDismiss = actions::dismissAddToPlaylist,
        )
    }

    update?.let { u ->
        AlertDialog(
            onDismissRequest = mainViewModel::dismissUpdate,
            title = { Text(stringResource(R.string.update_available_title, u.version)) },
            text = {
                Text(
                    u.notes.ifBlank { stringResource(R.string.update_available_body) },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 12,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.pageUrl)))
                    }
                    mainViewModel.dismissUpdate()
                }) { Text(stringResource(R.string.update_download)) }
            },
            dismissButton = {
                TextButton(onClick = mainViewModel::dismissUpdate) { Text(stringResource(R.string.later)) }
            },
        )
    }

    if (showStopConfirm) {
        AlertDialog(
            onDismissRequest = { showStopConfirm = false },
            title = { Text(stringResource(R.string.close_player_title)) },
            text = { Text(stringResource(R.string.close_player_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showStopConfirm = false
                    playerViewModel.stopAndClose()
                }) { Text(stringResource(R.string.close_player_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun TabIcon(tab: Tab, activeDownloads: Int) {
    if (tab.route == Routes.LIBRARY && activeDownloads > 0) {
        BadgedBox(badge = { Badge { Text("$activeDownloads") } }) {
            Icon(tab.icon, contentDescription = null)
        }
    } else {
        Icon(tab.icon, contentDescription = null)
    }
}

@Composable
private fun AppNavHost(
    navController: NavHostController,
    homeViewModel: HomeViewModel,
    searchViewModel: SearchViewModel,
    playlistsViewModel: PlaylistsViewModel,
    downloadsViewModel: DownloadsViewModel,
    settingsViewModel: SettingsViewModel,
    feedViewModel: FeedViewModel,
    libraryViewModel: LibraryViewModel,
    mainViewModel: MainViewModel,
    playerViewModel: PlayerViewModel,
    actions: VideoActionsViewModel,
    currentMediaId: String?,
    openPlayer: () -> Unit,
    openChannel: (String) -> Unit,
    navigateTab: (String) -> Unit,
    message: (String) -> Unit,
) {
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                viewModel = homeViewModel,
                playerViewModel = playerViewModel,
                playlistsViewModel = playlistsViewModel,
                actions = actions,
                onOpenPlayer = openPlayer,
                onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
                onOpenDownloads = { navController.navigate(Routes.OFFLINE) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenPlaylists = { navController.navigate(Routes.PLAYLISTS) },
                onOpenFeed = { navigateTab(Routes.FEED) },
                onOpenForYou = { navController.navigate(Routes.FOR_YOU) },
            )
        }
        composable(Routes.FOR_YOU) {
            val forYouViewModel: ForYouViewModel = hiltViewModel()
            ForYouScreen(
                viewModel = forYouViewModel,
                actions = actions,
                currentMediaId = currentMediaId,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SEARCH) {
            SearchScreen(
                viewModel = searchViewModel,
                actions = actions,
                onOpenChannel = openChannel,
            )
        }
        composable(Routes.FEED) {
            FeedScreen(
                viewModel = feedViewModel,
                actions = actions,
                onOpenChannel = openChannel,
                onMessage = message,
            )
        }
        composable(Routes.LIBRARY) {
            LibraryScreen(
                viewModel = libraryViewModel,
                actions = actions,
                currentMediaId = currentMediaId,
                onOpenPlaylists = { navController.navigate(Routes.PLAYLISTS) },
                onOpenDownloads = { navController.navigate(Routes.OFFLINE) },
                onOpenSubscriptions = { navigateTab(Routes.FEED) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenRoute = { navController.navigate(it) },
            )
        }
        composable(Routes.BOOKMARKS) {
            BookmarksScreen(
                viewModel = hiltViewModel<BookmarksViewModel>(),
                onPlayAt = { track, position ->
                    playerViewModel.playAt(track, position)
                    openPlayer()
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.STATS) {
            StatsScreen(hiltViewModel<StatsViewModel>(), actions, onBack = { navController.popBackStack() })
        }
        composable(Routes.STORAGE) {
            StorageScreen(hiltViewModel<StorageViewModel>(), onBack = { navController.popBackStack() })
        }
        composable(Routes.LOCAL) {
            LocalMusicScreen(hiltViewModel<LocalMusicViewModel>(), actions, currentMediaId, onBack = { navController.popBackStack() })
        }
        composable(Routes.ALARM) {
            AlarmScreen(hiltViewModel<AlarmViewModel>(), onBack = { navController.popBackStack() })
        }
        composable(Routes.CAR) {
            CarModeScreen(playerViewModel, onClose = { navController.popBackStack() })
        }
        composable(
            route = Routes.SMART,
            arguments = listOf(navArgument("list") { type = NavType.StringType; defaultValue = "" }),
        ) {
            SmartListScreen(hiltViewModel<SmartListViewModel>(), actions, currentMediaId, onBack = { navController.popBackStack() })
        }
        composable(
            route = Routes.CHANNEL,
            arguments = listOf(navArgument("url") { type = NavType.StringType; defaultValue = "" }),
        ) {
            val channelViewModel: ChannelViewModel = hiltViewModel()
            ChannelScreen(
                viewModel = channelViewModel,
                actions = actions,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.PLAYLISTS) {
            PlaylistsScreen(
                viewModel = playlistsViewModel,
                playerViewModel = playerViewModel,
                actions = actions,
                onOpenPlayer = openPlayer,
            )
        }
        composable(Routes.OFFLINE) {
            OfflineScreen(
                viewModel = downloadsViewModel,
                playerViewModel = playerViewModel,
                onOpenPlayer = openPlayer,
                onOpenVideoPlayer = { uri, title, sourceUrl ->
                    navController.navigate(Routes.videoPlayerRoute(uri, title, sourceUrl))
                },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = settingsViewModel,
                mainViewModel = mainViewModel,
                playerViewModel = playerViewModel,
                onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
            )
        }
        composable(Routes.ABOUT) {
            AboutScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.PLAYER) {
            PlayerScreen(
                viewModel = playerViewModel,
                onBack = { navController.popBackStack() },
                onOpenChannel = { url ->
                    navController.popBackStack()
                    openChannel(url)
                },
                onOpenCarMode = { navController.navigate(Routes.CAR) },
                onOpenAlarm = { navController.navigate(Routes.ALARM) },
                onNotInterested = actions::notInterested,
                onBlockChannel = actions::blockChannel,
            )
        }
        composable(Routes.DIAGNOSTICS) {
            val diagnosticsViewModel: DiagnosticsViewModel = hiltViewModel()
            DiagnosticsScreen(
                viewModel = diagnosticsViewModel,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Routes.VIDEO_PLAYER,
            arguments = listOf(
                navArgument("uri") { type = NavType.StringType; defaultValue = "" },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
                navArgument("source") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            VideoPlayerScreen(
                videoUri = entry.arguments?.getString("uri").orEmpty(),
                title = entry.arguments?.getString("title").orEmpty(),
                sourceUrl = entry.arguments?.getString("source").orEmpty(),
                onBack = { navController.popBackStack() },
            )
        }
    }
}
