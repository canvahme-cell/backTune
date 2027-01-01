package com.backtune.ui.screens

import com.backtune.ui.components.VoiceSearchButton
import com.backtune.data.ContentFilter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.extraction.newpipe.BrowseItem
import com.backtune.extraction.newpipe.ContentKind
import com.backtune.extraction.newpipe.SearchFilter
import com.backtune.ui.components.ChannelRow
import com.backtune.ui.components.PlaylistRow
import com.backtune.ui.components.SkeletonRows
import com.backtune.ui.components.VideoMenu
import com.backtune.ui.components.VideoRow
import com.backtune.ui.components.videoSubtitle
import com.backtune.ui.viewmodels.ExploreUiState
import com.backtune.ui.viewmodels.SearchViewModel
import com.backtune.ui.viewmodels.VideoActionsViewModel
import com.backtune.ui.viewmodels.toTrack

/** Explore tab: search YouTube, or browse trending charts when not searching. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    actions: VideoActionsViewModel,
    onOpenChannel: (String) -> Unit,
) {
    val ui by viewModel.uiState.collectAsState()
    val explore by viewModel.explore.collectAsState()
    val history by viewModel.history.collectAsState()
    val busyUrl by actions.busyUrl.collectAsState()
    val completed by actions.completedFormatsByUrl.collectAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    var fieldFocused by remember { mutableStateOf(false) }

    fun submit(q: String) {
        keyboard?.hide()
        viewModel.search(q)
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.explore_title), fontWeight = FontWeight.Bold) },
            navigationIcon = {
                if (ui.hasSearched || ui.isSearching) {
                    IconButton(onClick = viewModel::clearSearch) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        OutlinedTextField(
            value = ui.query,
            onValueChange = viewModel::onQueryChange,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (ui.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(18.dp))
                    }
                } else {
                    VoiceSearchButton(
                        bengaliFirst = viewModel.voiceBengali,
                        onLanguage = viewModel::setVoiceBengali,
                        onResult = ::submit,
                    )
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(ui.query) }),
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = Color.Transparent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .onFocusChanged { fieldFocused = it.isFocused },
        )

        val showSuggestions = fieldFocused && (
            (ui.query.isNotBlank() && ui.suggestions.isNotEmpty()) ||
                (ui.query.isBlank() && history.isNotEmpty())
            )

        Box(Modifier.fillMaxSize().imePadding()) {
            when {
                ui.hasSearched || ui.isSearching -> SearchResults(
                    ui = ui,
                    busyUrl = busyUrl,
                    completed = completed,
                    onFilter = viewModel::setFilter,
                    onCorrection = ::submit,
                    onLoadMore = viewModel::loadMore,
                    actions = actions,
                    onOpenChannel = onOpenChannel,
                )
                else -> ExploreContent(
                    explore = explore,
                    busyUrl = busyUrl,
                    completed = completed,
                    onSelectKiosk = viewModel::selectKiosk,
                    onRetry = viewModel::retryKiosks,
                    onLoadMore = viewModel::loadMoreKiosk,
                    actions = actions,
                    onOpenChannel = onOpenChannel,
                )
            }
            androidx.compose.animation.AnimatedVisibility(visible = showSuggestions) {
                SuggestionList(
                    suggestions = if (ui.query.isBlank()) history.map { it.query } else ui.suggestions,
                    isHistory = ui.query.isBlank(),
                    onPick = ::submit,
                    onFill = viewModel::onQueryChange,
                    onRemove = viewModel::removeHistory,
                    onClearAll = viewModel::clearHistory,
                )
            }
        }
    }
}

@Composable
private fun SuggestionList(
    suggestions: List<String>,
    isHistory: Boolean,
    onPick: (String) -> Unit,
    onFill: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(vertical = 6.dp)) {
            if (isHistory) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp)) {
                    Text(
                        stringResource(R.string.search_recent),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onClearAll) { Text(stringResource(R.string.clear_all)) }
                }
            }
            suggestions.take(8).forEach { s ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(s) }
                        .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                ) {
                    Icon(
                        if (isHistory) Icons.Rounded.History else Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(s, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (isHistory) {
                        IconButton(onClick = { onRemove(s) }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.remove), modifier = Modifier.size(16.dp))
                        }
                    } else {
                        IconButton(onClick = { onFill(s) }) {
                            Icon(Icons.Rounded.NorthWest, contentDescription = stringResource(R.string.search_fill), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResults(
    ui: com.backtune.ui.viewmodels.SearchUiState,
    busyUrl: String?,
    completed: Map<String, Set<String>>,
    onFilter: (SearchFilter) -> Unit,
    onCorrection: (String) -> Unit,
    onLoadMore: () -> Unit,
    actions: VideoActionsViewModel,
    onOpenChannel: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, ui.next) { if (nearEnd && ui.next != null) onLoadMore() }

    Column(Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SearchFilter.entries.forEach { f ->
                FilterChip(
                    selected = ui.filter == f,
                    onClick = { onFilter(f) },
                    label = { Text(stringResource(filterLabel(f))) },
                )
            }
        }
        if (ui.isSearching) {
            SkeletonRows(modifier = Modifier.padding(16.dp))
            return@Column
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = listBottomPadding(),
        ) {
            ui.correctedQuery?.let { corrected ->
                item {
                    TextButton(onClick = { onCorrection(corrected) }) {
                        Text(stringResource(R.string.search_did_you_mean, corrected))
                    }
                }
            }
            ui.error?.let { err ->
                item { ErrorText(err.message ?: stringResource(R.string.error_generic)) }
            }
            if (ui.results.isEmpty() && ui.error == null) {
                item { EmptyText(stringResource(R.string.search_no_results)) }
            }
            items(ui.results, key = { it.url }) { item ->
                BrowseItemRow(item, busyUrl, completed, actions, onOpenChannel)
            }
            if (ui.isLoadingMore) item { LoadingMore() }
        }
    }
}

@Composable
private fun ExploreContent(
    explore: ExploreUiState,
    busyUrl: String?,
    completed: Map<String, Set<String>>,
    onSelectKiosk: (String) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    actions: VideoActionsViewModel,
    onOpenChannel: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 5
        }
    }
    val blocked by actions.blockedKeys.collectAsState()
    val visible = remember(explore.items, blocked) {
        explore.items.filter { ContentFilter.allows(blocked, it.url, it.author) }
    }
    LaunchedEffect(nearEnd, explore.canLoadMore, explore.items.size) { if (nearEnd && explore.canLoadMore) onLoadMore() }

    Column(Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            explore.kiosks.forEach { k ->
                FilterChip(
                    selected = explore.selectedKiosk == k.id,
                    onClick = { onSelectKiosk(k.id) },
                    leadingIcon = if (explore.selectedKiosk == k.id && k.id != SearchViewModel.ALL && !k.id.startsWith(SearchViewModel.KW)) {
                        { Icon(Icons.Rounded.TrendingUp, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text(kioskLabel(k.id)) },
                )
            }
        }
        when {
            explore.isLoading -> SkeletonRows(modifier = Modifier.padding(16.dp))
            explore.error != null && explore.items.isEmpty() -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            ) {
                ErrorText(explore.error.message ?: stringResource(R.string.error_generic))
                TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = listBottomPadding(),
            ) {
                items(visible, key = { it.url }) { item ->
                    BrowseItemRow(item, busyUrl, completed, actions, onOpenChannel, suggested = true)
                }
                if (explore.isLoadingMore) item { LoadingMore() }
            }
        }
    }
}

/** Renders a video, channel or playlist result with its actions. */
@Composable
fun BrowseItemRow(
    item: BrowseItem,
    busyUrl: String?,
    completed: Map<String, Set<String>>,
    actions: VideoActionsViewModel,
    onOpenChannel: (String) -> Unit,
    /** Picked for the user rather than searched for: offer to hide it. */
    suggested: Boolean = false,
) {
    when (item.kind) {
        ContentKind.VIDEO -> {
            val track = remember(item.url) { item.toTrack() }
            VideoRow(
                title = item.title,
                subtitle = videoSubtitle(item.author, item.count, item.uploadedText),
                thumbnailUrl = item.thumbnailUrl,
                durationMs = item.durationMs,
                onClick = { actions.play(track) },
                isBusy = busyUrl == item.url,
                isDownloaded = completed[item.url]?.isNotEmpty() == true,
                isLive = item.isLive,
                menu = VideoMenu(
                    onPlayNext = { actions.playNext(track) },
                    onQueue = { actions.queue(track) },
                    onAddToPlaylist = { actions.askAddToPlaylist(track) },
                    onDownload = { actions.requestDownload(item.url) },
                    sourceUrl = item.url,
                    onNotInterested = if (suggested) ({ actions.notInterested(item.url, item.title) }) else null,
                    onBlockChannel = if (suggested && item.author.isNotBlank()) ({ actions.blockChannel(item.author) }) else null,
                ),
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        ContentKind.CHANNEL -> Box(Modifier.padding(horizontal = 12.dp)) {
            ChannelRow(item.title, item.thumbnailUrl, item.count) { onOpenChannel(item.url) }
        }
        ContentKind.PLAYLIST -> Box(Modifier.padding(horizontal = 12.dp)) {
            PlaylistRow(item.title, item.author, item.thumbnailUrl, item.count, busyUrl == item.url) {
                actions.playPlaylist(item.url)
            }
        }
    }
}

@Composable
fun listBottomPadding() = PaddingValues(
    top = 4.dp,
    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp,
)

@Composable
fun LoadingMore() {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

@Composable
fun ErrorText(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            message,
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
fun EmptyText(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
    Spacer(Modifier.height(8.dp))
}

private fun filterLabel(f: SearchFilter) = when (f) {
    SearchFilter.ALL -> R.string.filter_all
    SearchFilter.SONGS -> R.string.filter_songs
    SearchFilter.VIDEOS -> R.string.filter_videos
    SearchFilter.CHANNELS -> R.string.filter_channels
    SearchFilter.PLAYLISTS -> R.string.filter_playlists
}

@Composable
private fun kioskLabel(id: String): String {
    if (id == SearchViewModel.ALL) return stringResource(R.string.filter_all)
    if (id.startsWith(SearchViewModel.KW)) return id.removePrefix(SearchViewModel.KW)
    val lower = id.lowercase()
    return stringResource(
        when {
            "music" in lower -> R.string.kiosk_music
            "podcast" in lower -> R.string.kiosk_podcasts
            "gaming" in lower -> R.string.kiosk_gaming
            "movie" in lower -> R.string.kiosk_movies
            "live" in lower -> R.string.kiosk_live
            else -> R.string.kiosk_trending
        }
    )
}
