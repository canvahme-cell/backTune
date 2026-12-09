package com.backtune

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.backtune.data.AppSettingsManager
import com.backtune.player.ActivePlayerHolder
import com.backtune.ui.BackTuneApp
import com.backtune.ui.theme.BackTuneTheme
import com.backtune.ui.theme.ThemeMode
import com.backtune.ui.viewmodels.MainViewModel
import com.backtune.ui.viewmodels.NavRequest
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

val LocalIsInPipMode = staticCompositionLocalOf { false }

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsManager: AppSettingsManager

    @Inject
    lateinit var activePlayerHolder: ActivePlayerHolder

    private lateinit var viewModel: MainViewModel
    private val isInPipMode = MutableStateFlow(false)

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_TOGGLE_PLAY) return
            val player = activePlayerHolder.player.value ?: return
            if (player.isPlaying) player.pause() else player.play()
            updatePipParams()
        }
    }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Playback works either way; notification is best-effort. */ }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.backtune.core.AppLanguageManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            IntentFilter(ACTION_PIP_TOGGLE_PLAY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        handleShareIntent(intent)

        setContent {
            val appSettings by settingsManager.settings.collectAsState()
            val pipActive by isInPipMode.collectAsState()
            val livePlayer by activePlayerHolder.player.collectAsState()

            DisposableEffect(livePlayer, pipActive) {
                val p = livePlayer
                val listener = object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (pipActive) updatePipParams()
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (pipActive) updatePipParams()
                    }
                }
                p?.addListener(listener)
                onDispose { p?.removeListener(listener) }
            }
            val systemDark = isSystemInDarkTheme()
            val isDark = when (appSettings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            LaunchedEffect(isDark) {
                val style = if (isDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    )
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            BackTuneTheme(
                themeMode = appSettings.themeMode,
                dynamicColor = appSettings.dynamicColor,
                pureBlack = appSettings.pureBlack,
            ) {
                CompositionLocalProvider(LocalIsInPipMode provides pipActive) {
                    BackTuneApp(mainViewModel = viewModel)
                }
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode.value = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            updatePipParams()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val player = activePlayerHolder.player.value ?: return
        if (player.isPlaying && player.videoSize.width > 0 && player.videoSize.height > 0) {
            enterVideoPip()
        }
    }

    fun enterVideoPip() {
        runCatching {
            enterPictureInPictureMode(buildPipParams())
        }
    }

    private fun updatePipParams() {
        runCatching { setPictureInPictureParams(buildPipParams()) }
    }

    private fun buildPipParams(): PictureInPictureParams {
        val player = activePlayerHolder.player.value
        val isPlaying = player?.isPlaying == true
        val width = player?.videoSize?.width?.takeIf { it > 0 } ?: 16
        val height = player?.videoSize?.height?.takeIf { it > 0 } ?: 9
        // Clamp aspect ratio to Android's required PiP range (1:2.39 to 2.39:1).
        val ratio = (width.toFloat() / height.toFloat()).coerceIn(0.45f, 2.2f)
        val rational = Rational((ratio * 100).toInt(), 100)

        val toggleIntent = Intent(ACTION_PIP_TOGGLE_PLAY).setPackage(packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            101,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val iconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val label = if (isPlaying) "Pause" else "Play"
        val action = RemoteAction(Icon.createWithResource(this, iconRes), label, label, pendingIntent)

        return PictureInPictureParams.Builder()
            .setAspectRatio(rational)
            .setActions(listOf(action))
            .build()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /**
     * Shares ("Share" from YouTube/Facebook), opened links ("Open with
     * BackTune"), launcher shortcuts and notification taps.
     */
    private fun handleShareIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> if (intent.type?.startsWith("text/") == true) {
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let(viewModel::submitPendingUrl)
                // Sharing from YouTube/Facebook often pauses us via audio focus;
                // keep playing what was playing. The shared link only gets a preview.
                activePlayerHolder.resumeIfInterruptedByFocusLoss()
            }
            Intent.ACTION_VIEW -> intent.dataString?.let(viewModel::submitPendingUrl)
            ACTION_OPEN_FEED -> viewModel.requestNavigation(NavRequest.FEED)
            ACTION_OPEN_SEARCH -> viewModel.requestNavigation(NavRequest.SEARCH)
            ACTION_OPEN_LIBRARY -> viewModel.requestNavigation(NavRequest.LIBRARY)
            ACTION_PASTE_PLAY -> viewModel.requestNavigation(NavRequest.PASTE_AND_PLAY)
        }
    }

    companion object {
        const val ACTION_PIP_TOGGLE_PLAY = "com.backtune.ACTION_PIP_TOGGLE_PLAY"
        const val ACTION_OPEN_FEED = "com.backtune.action.OPEN_FEED"
        const val ACTION_OPEN_SEARCH = "com.backtune.action.OPEN_SEARCH"
        const val ACTION_OPEN_LIBRARY = "com.backtune.action.OPEN_LIBRARY"
        const val ACTION_PASTE_PLAY = "com.backtune.action.PASTE_PLAY"
    }
}
