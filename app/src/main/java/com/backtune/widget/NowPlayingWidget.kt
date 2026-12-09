package com.backtune.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.backtune.BuildConfig
import com.backtune.MainActivity
import com.backtune.R
import com.backtune.player.ActivePlayerHolder
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the widget shows; written by PlaybackService. */
data class NowPlayingSnapshot(
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val artwork: Bitmap? = null,
    val artworkUrl: String? = null,
)

object NowPlayingWidgetState {
    @Volatile
    var snapshot = NowPlayingSnapshot()
        private set

    /** Updates every placed widget; loads artwork only when it changes. */
    suspend fun publish(context: Context, title: String, artist: String, isPlaying: Boolean, artworkUrl: String?) {
        val old = snapshot
        val artwork = if (artworkUrl == old.artworkUrl) old.artwork else loadArtwork(context, artworkUrl)
        val next = NowPlayingSnapshot(title, artist, isPlaying, artwork, artworkUrl)
        if (next == old) return
        snapshot = next
        runCatching { NowPlayingWidget().updateAll(context) }
    }

    private suspend fun loadArtwork(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val result = context.imageLoader.execute(
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(256)
                        .allowHardware(false)
                        .build()
                )
                (result as? SuccessResult)?.drawable?.toBitmap(256, 256)
            }.getOrNull()
        }
    }
}

class NowPlayingWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                WidgetContent(NowPlayingWidgetState.snapshot)
            }
        }
    }

    @Composable
    private fun WidgetContent(state: NowPlayingSnapshot) {
        val openApp = actionStartActivity(
            Intent().setClassName(BuildConfig.APPLICATION_ID, MainActivity::class.java.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(20.dp)
                .background(GlanceTheme.colors.widgetBackground)
                .padding(10.dp)
                .clickable(openApp),
        ) {
            Box(
                modifier = GlanceModifier.size(56.dp).cornerRadius(12.dp)
                    .background(GlanceTheme.colors.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                val art = state.artwork
                if (art != null) {
                    Image(ImageProvider(art), contentDescription = null, modifier = GlanceModifier.size(56.dp).cornerRadius(12.dp))
                } else {
                    Image(ImageProvider(R.drawable.ic_widget_note), contentDescription = null, modifier = GlanceModifier.size(28.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer))
                }
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = state.title.ifBlank { context().getString(R.string.widget_nothing_playing) },
                    maxLines = 1,
                    style = TextStyle(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = GlanceTheme.colors.onSurface,
                    ),
                )
                if (state.artist.isNotBlank()) {
                    Text(
                        text = state.artist,
                        maxLines = 1,
                        style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                    )
                }
            }
            WidgetButton(R.drawable.ic_widget_prev, actionRunCallback<PreviousAction>())
            WidgetButton(
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                actionRunCallback<PlayPauseAction>(),
            )
            WidgetButton(R.drawable.ic_widget_next, actionRunCallback<NextAction>())
        }
    }

    @Composable
    private fun WidgetButton(icon: Int, action: androidx.glance.action.Action) {
        Box(
            modifier = GlanceModifier.size(40.dp).clickable(action),
            contentAlignment = Alignment.Center,
        ) {
            Image(ImageProvider(icon), contentDescription = null, modifier = GlanceModifier.size(26.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface))
        }
    }

    @Composable
    private fun context(): Context = androidx.glance.LocalContext.current
}

class NowPlayingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowPlayingWidget()
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun activePlayerHolder(): ActivePlayerHolder
}

private fun player(context: Context) =
    EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        .activePlayerHolder().player.value

/** With no running player, the buttons just open the app. */
private suspend fun withPlayerOrOpenApp(context: Context, block: (androidx.media3.exoplayer.ExoPlayer) -> Unit) {
    withContext(Dispatchers.Main) {
        val p = player(context)
        if (p == null || p.mediaItemCount == 0) {
            context.startActivity(
                Intent().setClassName(context.packageName, MainActivity::class.java.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } else {
            block(p)
        }
    }
}

class PlayPauseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withPlayerOrOpenApp(context) { p ->
            if (p.isPlaying) p.pause() else {
                if (p.playbackState == androidx.media3.common.Player.STATE_IDLE) p.prepare()
                p.play()
            }
        }
    }
}

class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withPlayerOrOpenApp(context) { it.seekToNextMediaItem() }
    }
}

class PreviousAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withPlayerOrOpenApp(context) { it.seekToPreviousMediaItem() }
    }
}
