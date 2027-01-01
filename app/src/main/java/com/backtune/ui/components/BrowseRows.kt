package com.backtune.ui.components

import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistAddCheck
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.backtune.R
import java.util.Locale

/** Menu actions offered on a video row; null hides the entry. */
class VideoMenu(
    val onPlayNext: (() -> Unit)? = null,
    val onQueue: (() -> Unit)? = null,
    val onAddToPlaylist: (() -> Unit)? = null,
    val onDownload: (() -> Unit)? = null,
    val onOpenChannel: (() -> Unit)? = null,
    /** The item's original web link: adds Copy link / Share link. */
    val sourceUrl: String? = null,
    /** Suggestions only: hide this one, or everything from its channel. */
    val onNotInterested: (() -> Unit)? = null,
    val onBlockChannel: (() -> Unit)? = null,
)

/** 16:9 thumbnail with a duration badge. */
@Composable
fun VideoThumbnail(url: String?, durationMs: Long, width: Dp, modifier: Modifier = Modifier, isLive: Boolean = false) {
    val height = width * 9f / 16f
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        if (durationMs > 0 || isLive) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (isLive) Color(0xFFC62828) else Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp),
            ) {
                Text(
                    if (isLive) stringResource(R.string.live_badge) else formatDuration(durationMs),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    durationMs: Long,
    onClick: () -> Unit,
    menu: VideoMenu,
    modifier: Modifier = Modifier,
    isBusy: Boolean = false,
    isDownloaded: Boolean = false,
    isCurrent: Boolean = false,
    isLive: Boolean = false,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
            .combinedClickable(
                enabled = !isBusy,
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuExpanded = true
                },
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        VideoThumbnail(thumbnailUrl, durationMs, width = 120.dp, isLive = isLive)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            IconButton(onClick = { menuExpanded = true }, enabled = !isBusy, modifier = Modifier.size(36.dp)) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.more_options),
                        tint = if (isDownloaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                menu.onPlayNext?.let { action ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_play_next)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null) },
                        onClick = { menuExpanded = false; action() },
                    )
                }
                menu.onQueue?.let { action ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_add_to_queue)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                        onClick = { menuExpanded = false; action() },
                    )
                }
                menu.onAddToPlaylist?.let { action ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_add_to_playlist)) },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistAddCheck, contentDescription = null) },
                        onClick = { menuExpanded = false; action() },
                    )
                }
                menu.onDownload?.let { action ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_download_formats)) },
                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        onClick = { menuExpanded = false; action() },
                    )
                }
                menu.onOpenChannel?.let { action ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_open_channel)) },
                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        onClick = { menuExpanded = false; action() },
                    )
                }
                menu.onNotInterested?.let { action ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.not_interested)) },
                        leadingIcon = { Icon(Icons.Rounded.ThumbDown, contentDescription = null) },
                        onClick = { menuExpanded = false; action() },
                    )
                }
                menu.onBlockChannel?.let { action ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.block_channel)) },
                        leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                        onClick = { menuExpanded = false; action() },
                    )
                }
                SourceLinkMenuItems(menu.sourceUrl, title, onDismiss = { menuExpanded = false })
            }
        }
    }
}

@Composable
fun ChannelAvatar(url: String?, size: Dp, name: String = "", modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
    ) {
        Text(
            name.trim().take(1).uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
fun ChannelRow(name: String, avatarUrl: String?, subscriberCount: Long, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickableCompat(onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Box(Modifier.width(120.dp), contentAlignment = Alignment.Center) {
            ChannelAvatar(avatarUrl, 64.dp, name)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subscriberCount >= 0) {
                Text(
                    stringResource(R.string.subscribers_count, formatCount(subscriberCount)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun PlaylistRow(title: String, author: String, thumbnailUrl: String?, videoCount: Long, isBusy: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickableCompat(onClick, enabled = !isBusy)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Box {
            VideoThumbnail(thumbnailUrl, 0L, width = 120.dp)
            Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(topStart = 8.dp, bottomEnd = 10.dp),
                modifier = Modifier.align(Alignment.BottomEnd),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    if (videoCount > 0) {
                        Spacer(Modifier.width(3.dp))
                        Text("$videoCount", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    stringResource(R.string.preview_playlist_tag),
                    author.takeIf { it.isNotBlank() },
                ).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
    }
}

/** Pulsing placeholder rows shown while a list loads. */
@Composable
fun SkeletonRows(count: Int = 6, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    val block = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(modifier.alpha(alpha), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(count) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(10.dp)).background(block))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth(0.9f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(block))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.55f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(block))
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

/** "Artist • 1.2M views • 3 days ago" for a video row. */
@Composable
fun videoSubtitle(author: String, views: Long, uploaded: String?): String {
    val viewsText = if (views >= 0) pluralStringResource(R.plurals.views_count, views.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), formatCount(views)) else null
    return listOfNotNull(author.takeIf { it.isNotBlank() }, viewsText, uploaded?.takeIf { it.isNotBlank() })
        .joinToString(" • ")
}

fun formatCount(n: Long): String = when {
    n >= 1_000_000_000 -> String.format(Locale.getDefault(), "%.1fB", n / 1e9)
    n >= 1_000_000 -> String.format(Locale.getDefault(), "%.1fM", n / 1e6)
    n >= 1_000 -> String.format(Locale.getDefault(), "%.1fK", n / 1e3)
    else -> n.toString()
}.replace(".0", "")

fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit, enabled: Boolean = true) =
    this.combinedClickable(enabled = enabled, onClick = onClick)
