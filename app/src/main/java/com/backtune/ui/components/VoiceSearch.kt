package com.backtune.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.backtune.R

/** Microphone button: pick Bengali or English, speak, and get the words back. */
@Composable
fun VoiceSearchButton(bengaliFirst: Boolean, onLanguage: (Boolean) -> Unit, onResult: (String) -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                ?.takeIf { it.isNotBlank() }?.let(onResult)
        }
    }

    fun listen(bengali: Boolean) {
        menu = false
        onLanguage(bengali)
        val language = if (bengali) "bn-BD" else "en-US"
        try {
            launcher.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.voice_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    Box {
        IconButton(onClick = { menu = true }) {
            Icon(Icons.Rounded.Mic, contentDescription = stringResource(R.string.voice_search))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            (if (bengaliFirst) listOf(true, false) else listOf(false, true)).forEach { bengali ->
                DropdownMenuItem(
                    text = { Text(stringResource(if (bengali) R.string.voice_bengali else R.string.voice_english)) },
                    leadingIcon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
                    onClick = { listen(bengali) },
                )
            }
        }
    }
}
