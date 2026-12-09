package com.backtune.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.backtune.R
import com.backtune.player.Lyrics
import com.backtune.player.LyricsText
import com.backtune.ui.viewmodels.LyricsUi
import com.backtune.ui.viewmodels.PlayerViewModel

/** Lyrics for the current track; synced lyrics follow and highlight playback. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSheet(
    viewModel: PlayerViewModel,
    positionMs: Long,
    onDismiss: () -> Unit,
) {
    val lyrics by viewModel.lyrics.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadLyrics() }
    LaunchedEffect(lyrics) { if (lyrics is LyricsUi.Idle) viewModel.loadLyrics() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f)) {
            Text(
                stringResource(R.string.lyrics),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            when (val l = lyrics) {
                LyricsUi.Idle, LyricsUi.Loading -> Centered { CircularProgressIndicator() }
                LyricsUi.Error -> Centered {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.lyrics_error), textAlign = TextAlign.Center)
                        TextButton(onClick = { viewModel.loadLyrics(force = true) }) { Text(stringResource(R.string.retry)) }
                    }
                }
                is LyricsUi.Ready -> when (val content = l.lyrics) {
                    is Lyrics.Synced -> SyncedLyrics(content, positionMs, onSeek = viewModel::seekTo)
                    is Lyrics.Plain -> Text(
                        content.text,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    Lyrics.NotFound -> Centered {
                        Text(
                            stringResource(R.string.lyrics_not_found),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.lyrics_source),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SyncedLyrics(lyrics: Lyrics.Synced, positionMs: Long, onSeek: (Long) -> Unit) {
    val active = remember(positionMs, lyrics) { LyricsText.activeIndex(lyrics.lines, positionMs) }
    val listState = rememberLazyListState()
    LaunchedEffect(active) {
        if (active >= 0) listState.animateScrollToItem((active - 2).coerceAtLeast(0))
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        modifier = Modifier.fillMaxHeight(0.9f),
    ) {
        itemsIndexed(lyrics.lines) { index, line ->
            val isActive = index == active
            val color by animateColorAsState(
                if (isActive) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface.copy(alpha = if (index < active) 0.45f else 0.75f),
                label = "lyricColor",
            )
            Text(
                line.text.ifBlank { "♪" },
                style = if (isActive) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = color,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSeek(line.timeMs) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { content() }
}
