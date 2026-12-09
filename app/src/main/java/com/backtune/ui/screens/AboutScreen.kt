package com.backtune.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.backtune.BuildConfig
import com.backtune.R

private data class License(val name: String, val license: String)

private val licenses = listOf(
    License("NewPipe Extractor", "GPL-3.0"),
    License("AndroidX Media3 (ExoPlayer)", "Apache-2.0"),
    License("Jetpack Compose, Room, DataStore, WorkManager, Glance", "Apache-2.0"),
    License("Dagger Hilt", "Apache-2.0"),
    License("Kotlin & kotlinx.coroutines", "Apache-2.0"),
    License("OkHttp", "Apache-2.0"),
    License("Coil", "Apache-2.0"),
    License("Mozilla Rhino (via NewPipe)", "MPL-2.0"),
    License("jsoup (via NewPipe)", "MIT"),
    License("LRCLIB lyrics service", "Public data, no key"),
    License("SponsorBlock data", "CC BY-NC-SA 4.0"),
)

/** Version, privacy statement and open-source licenses. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.about_title), fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        LazyColumn(contentPadding = listBottomPadding(), modifier = Modifier.padding(horizontal = 16.dp)) {
            item {
                Text("BackTune", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Card(stringResource(R.string.privacy_title), stringResource(R.string.privacy_body))
                Spacer(Modifier.height(12.dp))
                Card(stringResource(R.string.disclaimer_title), stringResource(R.string.disclaimer_body))
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.licenses_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
            }
            items(licenses) { l ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(l.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(l.license, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Card(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
