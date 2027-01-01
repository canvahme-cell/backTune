package com.backtune.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.backtune.core.DispatcherProvider
import com.backtune.player.SimpleTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Songs already on the phone, read from Android's media library. */
@Singleton
class LocalMusicRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) {
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    suspend fun load(): List<SimpleTrack> = withContext(dispatchers.io) {
        if (!hasPermission()) return@withContext emptyList()
        val columns = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.ALBUM_ID,
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                columns,
                // Leaves out ringtones, notification sounds and very short clips.
                "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= $MIN_DURATION_MS",
                null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
            )?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val id = ID_PREFIX + c.getLong(0)
                        add(
                            SimpleTrack(
                                id = id,
                                title = c.getString(1).orEmpty(),
                                author = c.getString(2)?.takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty(),
                                durationMs = c.getLong(3),
                                thumbnailUrl = ContentUris.withAppendedId(ALBUM_ART, c.getLong(5)).toString(),
                                streamUrl = uriFor(id).orEmpty(),
                                mimeType = c.getString(4) ?: "audio/mpeg",
                                sourceUrl = "",
                            )
                        )
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    companion object {
        /** Starts with "offline:" so these never enter the online history. */
        const val ID_PREFIX = "offline:ms:"
        private const val MIN_DURATION_MS = 30_000
        private val ALBUM_ART: Uri by lazy { Uri.parse("content://media/external/audio/albumart") }

        val permission: String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE

        /** File address of a song on the phone, or null for any other track id. */
        fun uriFor(trackId: String): String? =
            trackId.removePrefix(ID_PREFIX).takeIf { trackId.startsWith(ID_PREFIX) && it.toLongOrNull() != null }
                ?.let { "content://media/external/audio/media/$it" }
    }
}
