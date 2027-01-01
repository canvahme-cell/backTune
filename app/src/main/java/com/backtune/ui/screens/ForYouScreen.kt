package com.backtune.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.ui.components.SkeletonRows
import com.backtune.ui.components.VideoMenu
import com.backtune.ui.components.VideoRow
import com.backtune.ui.viewmodels.ForYouViewModel
import com.backtune.ui.viewmodels.VideoActionsViewModel
import com.backtune.ui.viewmodels.toTrack

/**
 * Endless "For you": scrolling near the end loads more picks. Tapping a
 * track plays the list from there, so listening carries on by itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForYouScreen(
    viewModel: ForYouViewModel,
    actions: VideoActionsViewModel,
    currentMediaId: String?,
    onBack: () -> Unit,
) {
    val items by viewModel.items.collectAsState()
    val hasMore by viewModel.hasMore.collectAsState()
    val loadingMore by viewModel.loadingMore.collectAsState()
    val refreshing by viewModel.refreshing.collectAsState()
    val busyUrl by actions.busyUrl.collectAsState()
    val completed by actions.completedFormatsByUrl.collectAsState()
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, items.size, hasMore) {
        if (nearEnd && hasMore && items.isNotEmpty()) viewModel.loadMore()
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.home_for_you), fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        PullToRefreshBox(
            isRefreshing = refreshing && items.isNotEmpty(),
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                items.isEmpty() && (refreshing || loadingMore) ->
                    SkeletonRows(modifier = Modifier.padding(16.dp))
                items.isEmpty() -> EmptyText(stringResource(R.string.for_you_empty))
                else -> LazyColumn(state = listState, contentPadding = listBottomPadding(), modifier = Modifier.fillMaxSize()) {
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            Button(onClick = { actions.playAll(items.map { it.toTrack() }) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.play_all))
                            }
                            FilledTonalButton(onClick = { actions.playAll(items.map { it.toTrack() }, shuffle = true) }) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.shuffle))
                            }
                        }
                        Text(
                            stringResource(R.string.for_you_explainer),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    itemsIndexed(items, key = { _, it -> it.url }) { index, item ->
                        val track = remember(item.url) { item.toTrack() }
                        VideoRow(
                            title = item.title,
                            subtitle = item.author,
                            thumbnailUrl = item.thumbnailUrl,
                            durationMs = item.durationMs,
                            isCurrent = item.url == currentMediaId,
                            isBusy = busyUrl == item.url,
                            isDownloaded = completed[item.url]?.isNotEmpty() == true,
                            // Play from here: the rest of the list follows in the queue.
                            onClick = { actions.playAll(items.map { it.toTrack() }, startIndex = index) },
                            menu = VideoMenu(
                                onPlayNext = { actions.playNext(track) },
                                onQueue = { actions.queue(track) },
                                onAddToPlaylist = { actions.askAddToPlaylist(track) },
                                onDownload = { actions.requestDownload(item.url) },
                                sourceUrl = item.url,
                                onNotInterested = { actions.notInterested(item.url, item.title) },
                                onBlockChannel = if (item.author.isNotBlank()) ({ actions.blockChannel(item.author) }) else null,
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    if (loadingMore) item { LoadingMore() }
                    if (!hasMore) item { EmptyText(stringResource(R.string.for_you_end)) }
                }
            }
        }
    }
}
