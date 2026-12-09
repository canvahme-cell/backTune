package com.backtune.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Space taken at the bottom by the app's overlays: the system navigation
 * bar, the bottom tab bar and, while something is loaded, the mini player.
 * Snackbars use it so they show above those instead of hidden behind them.
 */
@Composable
fun bottomOverlayPadding(hasMedia: Boolean): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
        80.dp + if (hasMedia) 72.dp else 0.dp
