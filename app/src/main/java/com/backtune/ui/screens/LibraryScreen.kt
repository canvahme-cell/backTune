package com.backtune.ui.screens

import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.AutoAwesome
import com.backtune.ui.Routes
import com.backtune.data.SmartList
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.ui.components.SectionHeader
import com.backtune.ui.components.VideoMenu
import com.backtune.ui.components.VideoRow
import com.backtune.ui.viewmodels.LibraryViewModel
import com.backtune.ui.viewmodels.VideoActionsViewModel

/** Library tab: playlists, downloads, channels and favorites in one place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    actions: VideoActionsViewModel,
    currentMediaId: String?,
    onOpenPlaylists: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRoute: (String) -> Unit,
) {
    val favorites by viewModel.favorites.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val channels by viewModel.channels.collectAsState()
    val downloads by viewModel.downloadCount.collectAsState()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.nav_library), fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.nav_settings))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        LazyColumn(contentPadding = listBottomPadding(), modifier = Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LibraryTile(
                            icon = Icons.AutoMirrored.Rounded.QueueMusic,
                            title = stringResource(R.string.library_playlists),
                            count = pluralStringResource(R.plurals.playlists_count, playlists.size, playlists.size),
                            onClick = onOpenPlaylists,
                            modifier = Modifier.weight(1f),
                        )
                        LibraryTile(
                            icon = Icons.Rounded.DownloadDone,
                            title = stringResource(R.string.library_downloads),
                            count = pluralStringResource(R.plurals.items_count, downloads, downloads),
                            onClick = onOpenDownloads,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LibraryTile(
                            icon = Icons.Rounded.Subscriptions,
                            title = stringResource(R.string.library_channels),
                            count = pluralStringResource(R.plurals.channels_count, channels.size, channels.size),
                            onClick = onOpenSubscriptions,
                            modifier = Modifier.weight(1f),
                        )
                        LibraryTile(
                            icon = Icons.Rounded.Favorite,
                            title = stringResource(R.string.library_favorites),
                            count = pluralStringResource(R.plurals.items_count, favorites.size, favorites.size),
                            onClick = {},
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp)) {
                    SmartList.entries.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { list ->
                                LibraryLink(
                                    Icons.Rounded.AutoAwesome, stringResource(list.label()), Modifier.weight(1f),
                                ) { onOpenRoute(Routes.smartRoute(list.name)) }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LibraryLink(Icons.Rounded.Bookmarks, stringResource(R.string.bookmarks), Modifier.weight(1f)) { onOpenRoute(Routes.BOOKMARKS) }
                        LibraryLink(Icons.Rounded.PhoneAndroid, stringResource(R.string.local_music), Modifier.weight(1f)) { onOpenRoute(Routes.LOCAL) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LibraryLink(Icons.Rounded.BarChart, stringResource(R.string.stats_title), Modifier.weight(1f)) { onOpenRoute(Routes.STATS) }
                        LibraryLink(Icons.Rounded.Storage, stringResource(R.string.storage_title), Modifier.weight(1f)) { onOpenRoute(Routes.STORAGE) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LibraryLink(Icons.Rounded.Alarm, stringResource(R.string.alarm_title), Modifier.weight(1f)) { onOpenRoute(Routes.ALARM) }
                        LibraryLink(Icons.Rounded.DirectionsCar, stringResource(R.string.car_mode), Modifier.weight(1f)) { onOpenRoute(Routes.CAR) }
                    }
                }
            }
            item {
                SectionHeader(
                    stringResource(R.string.library_favorites),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    if (favorites.isNotEmpty()) {
                        IconButton(onClick = { actions.downloadAll(viewModel.favoritesAsTracks()) }) {
                            Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.download_all))
                        }
                        IconButton(onClick = { actions.playAll(viewModel.favoritesAsTracks()) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.play_all))
                        }
                        IconButton(onClick = { actions.playAll(viewModel.favoritesAsTracks(), shuffle = true) }) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(R.string.shuffle))
                        }
                    }
                }
            }
            if (favorites.isEmpty()) {
                item { EmptyText(stringResource(R.string.favorites_empty)) }
            }
            itemsIndexed(favorites, key = { _, t -> t.id }) { index, t ->
                VideoRow(
                    title = t.title,
                    subtitle = t.author,
                    thumbnailUrl = t.thumbnailUrl,
                    durationMs = t.durationMs,
                    isCurrent = t.id == currentMediaId,
                    onClick = { actions.playAll(viewModel.favoritesAsTracks(), startIndex = index) },
                    menu = VideoMenu(
                        onPlayNext = { actions.playNext(viewModel.favoritesAsTracks()[index]) },
                        onQueue = { actions.queue(viewModel.favoritesAsTracks()[index]) },
                        onAddToPlaylist = { actions.askAddToPlaylist(viewModel.favoritesAsTracks()[index]) },
                        onDownload = { actions.requestDownload(t.sourceUrl) },
                        sourceUrl = t.sourceUrl,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryLink(icon: ImageVector, title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
    }
}

@Composable
private fun LibraryTile(
    icon: ImageVector,
    title: String,
    count: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(count, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
