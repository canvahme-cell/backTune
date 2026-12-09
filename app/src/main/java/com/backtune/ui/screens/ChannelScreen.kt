package com.backtune.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.backtune.R
import com.backtune.ui.components.ChannelAvatar
import com.backtune.ui.components.SkeletonRows
import com.backtune.ui.components.formatCount
import com.backtune.ui.viewmodels.ChannelViewModel
import com.backtune.ui.viewmodels.VideoActionsViewModel
import com.backtune.ui.viewmodels.toTrack

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelScreen(
    viewModel: ChannelViewModel,
    actions: VideoActionsViewModel,
    onBack: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val subscribed by viewModel.isSubscribed.collectAsState()
    val busyUrl by actions.busyUrl.collectAsState()
    val completed by actions.completedFormatsByUrl.collectAsState()
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, ui.next) { if (nearEnd && ui.next != null) viewModel.loadMore() }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(ui.details?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        val details = ui.details
        when {
            ui.isLoading -> SkeletonRows(modifier = Modifier.padding(16.dp))
            details == null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            ) {
                ErrorText(ui.error?.message ?: stringResource(R.string.error_generic))
                TextButton(onClick = viewModel::load) { Text(stringResource(R.string.retry)) }
            }
            else -> LazyColumn(state = listState, contentPadding = listBottomPadding()) {
                item {
                    Column {
                        if (!details.bannerUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = details.bannerUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .aspectRatio(5.5f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            )
                            Spacer(Modifier.height(14.dp))
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            ChannelAvatar(details.avatarUrl, 72.dp, details.name)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    details.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (details.subscriberCount >= 0) {
                                    Text(
                                        stringResource(R.string.subscribers_count, formatCount(details.subscriberCount)),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            if (subscribed) {
                                OutlinedButton(onClick = viewModel::toggleSubscribe) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.subscribed))
                                }
                            } else {
                                Button(onClick = viewModel::toggleSubscribe) { Text(stringResource(R.string.subscribe)) }
                            }
                            FilledTonalButton(
                                onClick = { actions.playAll(ui.videos.map { it.toTrack() }) },
                                enabled = ui.videos.isNotEmpty(),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.play_all), modifier = Modifier.size(18.dp))
                            }
                            FilledTonalButton(
                                onClick = { actions.playAll(ui.videos.map { it.toTrack() }, shuffle = true) },
                                enabled = ui.videos.isNotEmpty(),
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(R.string.shuffle), modifier = Modifier.size(18.dp))
                            }
                        }
                        if (details.description.isNotBlank()) {
                            Text(
                                details.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                        Text(
                            stringResource(R.string.channel_videos),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                        )
                    }
                }
                items(ui.videos, key = { it.url }) { item ->
                    BrowseItemRow(item, busyUrl, completed, actions, onOpenChannel = {})
                }
                if (ui.isLoadingMore) item { LoadingMore() }
                if (ui.videos.isEmpty()) item { Box(Modifier.fillMaxWidth()) { EmptyText(stringResource(R.string.channel_no_videos)) } }
            }
        }
    }
}
