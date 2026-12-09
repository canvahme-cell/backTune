package com.backtune.ui.viewmodels

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.core.DispatcherProvider
import com.backtune.data.model.DownloadEntity
import com.backtune.data.model.DownloadStatus
import com.backtune.download.MediaDownloadManager
import com.backtune.player.SimpleTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

enum class OfflineFilter {
    ALL,
    AUDIO,
    VIDEO,
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadManager: MediaDownloadManager,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val _filter = MutableStateFlow(OfflineFilter.ALL)
    val filter: StateFlow<OfflineFilter> = _filter.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _missingIds = MutableStateFlow<Set<String>>(emptySet())
    val missingIds: StateFlow<Set<String>> = _missingIds.asStateFlow()

    val allDownloads: StateFlow<List<DownloadEntity>> = downloadManager.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredCompleted: StateFlow<List<DownloadEntity>> = combine(
        allDownloads,
        _filter,
        _query,
    ) { list, filter, query ->
        val q = query.trim()
        list.asSequence()
            .filter { it.status == DownloadStatus.COMPLETED }
            .filter { item ->
                when (filter) {
                    OfflineFilter.ALL -> true
                    OfflineFilter.AUDIO -> !item.isVideo
                    OfflineFilter.VIDEO -> item.isVideo
                }
            }
            .filter { item ->
                q.isEmpty() ||
                    item.title.contains(q, ignoreCase = true) ||
                    item.author.contains(q, ignoreCase = true)
            }
            .toList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeDownloads: StateFlow<List<DownloadEntity>> = allDownloads
        .map { list -> list.filter { it.status != DownloadStatus.COMPLETED } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setFilter(filter: OfflineFilter) {
        _filter.value = filter
    }

    fun onQueryChange(query: String) {
        _query.value = query
    }

    fun verifyFilesExist() {
        viewModelScope.launch {
            val completed = allDownloads.value.filter { it.status == DownloadStatus.COMPLETED }
            val missing = withContext(dispatchers.io) {
                completed.filter { !uriExists(it.fileUri) }.map { it.id }.toSet()
            }
            _missingIds.value = missing
        }
    }

    private fun uriExists(uriStr: String?): Boolean {
        if (uriStr.isNullOrBlank()) return false
        return runCatching {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file") {
                val path = uri.path ?: return false
                File(path).exists()
            } else {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }
        }.getOrDefault(false)
    }

    fun cancel(id: String) = downloadManager.cancel(id)

    fun delete(entity: DownloadEntity) = downloadManager.delete(entity)

    fun offlineAudioQueue(): List<SimpleTrack> {
        val missing = _missingIds.value
        return allDownloads.value
            .asSequence()
            .filter { it.status == DownloadStatus.COMPLETED && !it.isVideo && it.id !in missing }
            .mapNotNull(::toOfflineTrack)
            .toList()
    }

    fun toOfflineTrack(entity: DownloadEntity): SimpleTrack? {
        val uri = entity.fileUri ?: return null
        return SimpleTrack(
            id = "offline:${entity.id}",
            title = entity.title,
            author = entity.author,
            durationMs = 0L,
            thumbnailUrl = entity.thumbnailUrl,
            streamUrl = uri,
            mimeType = entity.mimeType,
            sourceUrl = entity.sourceUrl,
        )
    }
}
