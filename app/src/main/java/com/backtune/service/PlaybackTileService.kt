package com.backtune.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.media3.common.Player
import com.backtune.MainActivity
import com.backtune.R
import com.backtune.player.ActivePlayerHolder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Quick Settings tile: play/pause what's loaded, or open the app when
 * nothing is. The label shows the current track while one is loaded.
 */
@AndroidEntryPoint
class PlaybackTileService : TileService() {

    @Inject lateinit var activePlayerHolder: ActivePlayerHolder

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val player = activePlayerHolder.player.value
        if (player == null || player.mediaItemCount == 0) {
            openApp()
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val player = activePlayerHolder.player.value
        val title = player?.currentMediaItem?.mediaMetadata?.title?.toString()
        tile.state = if (player?.isPlaying == true) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = title
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
