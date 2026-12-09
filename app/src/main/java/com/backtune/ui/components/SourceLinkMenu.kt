package com.backtune.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.backtune.R
import com.backtune.core.SourceLinks

/** Puts [url] on the clipboard. Android 13+ confirms on its own; older versions get a toast. */
fun copySourceLink(context: Context, url: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.source_link_label), url))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
    }
}

/** Opens the system share sheet with [url] as plain text. */
fun shareSourceLink(context: Context, url: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        if (title.isNotBlank()) putExtra(Intent.EXTRA_TITLE, title)
    }
    val chooser = Intent.createChooser(send, context.getString(R.string.action_share_link))
    if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(chooser) }
}

/**
 * "Copy link" (with the site underneath) and "Share link" entries for any item
 * menu. Shows nothing when the item has no web link, so callers can always add it.
 */
@Composable
fun SourceLinkMenuItems(url: String?, title: String, onDismiss: () -> Unit) {
    val link = SourceLinks.shareable(url) ?: return
    val context = LocalContext.current
    DropdownMenuItem(
        text = {
            Column {
                Text(stringResource(R.string.action_copy_link))
                SourceLinks.host(link)?.let { host ->
                    Text(
                        host,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
        onClick = {
            onDismiss()
            copySourceLink(context, link)
        },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.action_share_link)) },
        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
        onClick = {
            onDismiss()
            shareSourceLink(context, link, title)
        },
    )
}
