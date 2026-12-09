package com.backtune.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.backtune.R
import com.backtune.data.model.FeedItemEntity
import com.backtune.data.model.PlaylistSummary
import com.backtune.data.model.TrackEntity
import com.backtune.extraction.SearchResultItem
import com.backtune.ui.components.SectionHeader
import com.backtune.ui.components.VideoThumbnail

/** A horizontally scrolling Home row with a title. */
@Composable
private fun Shelf(
    title: String,
    action: (@Composable () -> Unit)? = null,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    SectionHeader(title, action = action)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(end = 8.dp),
        content = content,
    )
}

@Composable
private fun ShelfCard(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    durationMs: Long,
    onClick: () -> Unit,
    width: Dp = 168.dp,
    progress: Float? = null,
) {
    Column(
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        VideoThumbnail(thumbnailUrl, durationMs, width = width)
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp).padding(horizontal = 2.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ContinueListeningShelf(tracks: List<TrackEntity>, onPlay: (TrackEntity) -> Unit) {
    if (tracks.isEmpty()) return
    Shelf(stringResource(R.string.home_continue_listening)) {
        items(tracks, key = { "cl_" + it.id }) { t ->
            ShelfCard(
                title = t.title,
                subtitle = t.author,
                thumbnailUrl = t.thumbnailUrl,
                durationMs = 0L,
                onClick = { onPlay(t) },
                progress = if (t.durationMs > 0) (t.resumePositionMs.toFloat() / t.durationMs).coerceIn(0f, 1f) else null,
            )
        }
    }
}

@Composable
fun ForYouShelf(
    items: List<SearchResultItem>,
    loading: Boolean,
    onPlay: (SearchResultItem) -> Unit,
    onRefresh: () -> Unit,
    onSeeAll: () -> Unit,
) {
    if (items.isEmpty() && !loading) return
    Shelf(
        stringResource(R.string.home_for_you),
        action = {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.refresh))
                }
            }
            if (items.isNotEmpty()) TextButton(onClick = onSeeAll) { Text(stringResource(R.string.see_all)) }
        },
    ) {
        items(items, key = { "fy_" + it.url }) { item ->
            ShelfCard(item.title, item.author, item.thumbnailUrl, item.durationMs, onClick = { onPlay(item) })
        }
    }
}

@Composable
fun SubscriptionsShelf(items: List<FeedItemEntity>, onPlay: (FeedItemEntity) -> Unit, onSeeAll: () -> Unit) {
    if (items.isEmpty()) return
    Shelf(
        stringResource(R.string.home_new_from_subscriptions),
        action = { TextButton(onClick = onSeeAll) { Text(stringResource(R.string.see_all)) } },
    ) {
        items(items, key = { "sub_" + it.videoUrl }) { item ->
            ShelfCard(item.title, item.channelName, item.thumbnailUrl, 0L, onClick = { onPlay(item) })
        }
    }
}

@Composable
fun PlaylistsShelf(playlists: List<PlaylistSummary>, onOpen: () -> Unit) {
    if (playlists.isEmpty()) return
    Shelf(
        stringResource(R.string.home_your_playlists),
        action = { TextButton(onClick = onOpen) { Text(stringResource(R.string.see_all)) } },
    ) {
        items(playlists, key = { "pl_" + it.id }) { pl ->
            Column(
                modifier = Modifier
                    .width(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpen),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(36.dp),
                    )
                    if (!pl.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = pl.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(pl.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    pluralStringResource(R.plurals.items_count, pl.trackCount, pl.trackCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
