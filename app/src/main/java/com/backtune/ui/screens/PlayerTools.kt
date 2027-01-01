package com.backtune.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RepeatOn
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.data.model.BookmarkEntity
import com.backtune.player.AbSection
import com.backtune.ui.components.formatDuration
import com.backtune.ui.viewmodels.PlayerViewModel

/** What the player's overflow menu can open. */
class PlayerToolActions(
    val onBookmarks: () -> Unit,
    val onAbRepeat: (() -> Unit)?,
    val onCast: (() -> Unit)?,
    val onCarMode: () -> Unit,
    val onAlarm: () -> Unit,
    val onNotInterested: (() -> Unit)?,
    val onBlockChannel: (() -> Unit)?,
)

@Composable
fun PlayerToolMenuItems(actions: PlayerToolActions, onDismiss: () -> Unit) {
    @Composable
    fun entry(text: Int, icon: ImageVector, action: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(text)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = {
            onDismiss()
            action()
        },
    )
    entry(R.string.bookmarks, Icons.Rounded.Bookmarks, actions.onBookmarks)
    actions.onAbRepeat?.let { entry(R.string.ab_repeat, Icons.Rounded.RepeatOn, it) }
    actions.onCast?.let { entry(R.string.cast_to_tv, Icons.Rounded.Cast, it) }
    entry(R.string.car_mode, Icons.Rounded.DirectionsCar, actions.onCarMode)
    entry(R.string.alarm_wake_with_this, Icons.Rounded.Alarm, actions.onAlarm)
    actions.onNotInterested?.let { entry(R.string.not_interested, Icons.Rounded.ThumbDown, it) }
    actions.onBlockChannel?.let { entry(R.string.block_channel, Icons.Rounded.Block, it) }
}

/** Shown under the seek bar while an A-B section is being set or repeated. */
@Composable
fun AbRepeatBar(section: AbSection, onMark: () -> Unit, onClear: () -> Unit) {
    val end = section.endMs
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp)) {
            Text(
                if (end == null) stringResource(R.string.ab_waiting, formatDuration(section.startMs))
                else stringResource(R.string.ab_active, formatDuration(section.startMs), formatDuration(end)),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (end == null) TextButton(onClick = onMark) { Text(stringResource(R.string.ab_set_end)) }
            IconButton(onClick = onClear, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.ab_clear), modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Bookmarks of the track being played. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    val bookmarks by viewModel.bookmarks.collectAsState()
    val state by viewModel.state.collectAsState()
    // The moment the button was pressed, not when typing the note ends.
    var addingAt by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<BookmarkEntity?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.bookmarks),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { addingAt = state.positionMs }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.bookmark_add_here, formatDuration(state.positionMs)))
                }
            }
            Spacer(Modifier.height(8.dp))
            if (bookmarks.isEmpty()) EmptyText(stringResource(R.string.bookmarks_empty_track))
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(bookmarks, key = { it.id }) { b ->
                    BookmarkLine(
                        bookmark = b,
                        onClick = {
                            viewModel.seekTo(b.positionMs)
                            onDismiss()
                        },
                        onEdit = { editing = b },
                        onDelete = { viewModel.deleteBookmark(b.id) },
                    )
                }
            }
        }
    }
    addingAt?.let { at ->
        NoteDialog(title = formatDuration(at), initial = "", onSave = { viewModel.addBookmark(it, at); addingAt = null }) { addingAt = null }
    }
    editing?.let { b ->
        NoteDialog(title = formatDuration(b.positionMs), initial = b.note, onSave = { viewModel.updateBookmark(b, it); editing = null }) { editing = null }
    }
}

@Composable
fun BookmarkLine(bookmark: BookmarkEntity, onClick: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 4.dp, horizontal = 4.dp),
    ) {
        Text(
            formatDuration(bookmark.positionMs),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(68.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                bookmark.note.ifBlank { stringResource(R.string.bookmark_no_note) },
                style = MaterialTheme.typography.bodyMedium,
                color = if (bookmark.note.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
            )
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.bookmark_edit), modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.delete), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun NoteDialog(title: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.bookmark_note)) },
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Devices to cast to, or the connected one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(viewModel: PlayerViewModel, onDismiss: () -> Unit) {
    val devices by viewModel.castDevices.collectAsState()
    val cast by viewModel.castState.collectAsState()
    DisposableEffect(Unit) {
        viewModel.startCastDiscovery()
        onDispose { viewModel.stopCastDiscovery() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(
                stringResource(R.string.cast_to_tv),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            cast.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            if (cast.isCasting) {
                Text(stringResource(R.string.cast_playing_on, cast.deviceName.orEmpty()), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { viewModel.disconnectCast(); onDismiss() }) { Text(stringResource(R.string.cast_stop)) }
            } else {
                devices.forEach { d ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !cast.isConnecting) { viewModel.connectCast(d.id) }
                            .padding(vertical = 14.dp, horizontal = 4.dp),
                    ) {
                        Icon(Icons.Rounded.Tv, contentDescription = null)
                        Spacer(Modifier.width(14.dp))
                        Text(d.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (devices.isEmpty() || cast.isConnecting) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(if (cast.isConnecting) R.string.cast_connecting else R.string.cast_searching))
                    }
                }
            }
        }
    }
}
