package com.backtune.ui.viewmodels

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.R
import com.backtune.data.model.FeedItemEntity
import com.backtune.data.model.SubscriptionEntity
import com.backtune.data.subscriptions.SubscriptionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FeedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: SubscriptionRepository,
) : ViewModel() {

    val subscriptions: StateFlow<List<SubscriptionEntity>> = repo.observeSubscriptions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val feed: StateFlow<List<FeedItemEntity>> = repo.observeFeed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var lastAutoRefreshMs = 0L

    /** Refreshes when the tab opens, at most every 15 minutes. */
    fun refreshIfStale() {
        if (System.currentTimeMillis() - lastAutoRefreshMs < 15 * 60_000) return
        refresh()
    }

    fun refresh() {
        if (_refreshing.value) return
        lastAutoRefreshMs = System.currentTimeMillis()
        _refreshing.value = true
        viewModelScope.launch {
            if (repo.count() > 0) {
                val result = repo.refreshFeed()
                if (result.failedChannels > 0 && result.failedChannels == subscriptions.value.size) {
                    _message.value = context.getString(R.string.feed_refresh_failed)
                }
            }
            _refreshing.value = false
        }
    }

    fun import(uri: Uri) {
        _busy.value = true
        viewModelScope.launch {
            repo.importFile(uri)
                .onSuccess { added ->
                    _message.value = context.resources.getQuantityString(R.plurals.subscriptions_imported, added, added)
                    _busy.value = false
                    refresh()
                }
                .onFailure {
                    _message.value = context.getString(R.string.subscriptions_import_failed, it.message.orEmpty())
                    _busy.value = false
                }
        }
    }

    fun addByLink(input: String) {
        if (input.isBlank()) return
        _busy.value = true
        viewModelScope.launch {
            val name = repo.addByLink(input)
            _message.value = if (name != null) context.getString(R.string.subscribed_to, name)
            else context.getString(R.string.channel_not_found)
            _busy.value = false
        }
    }

    fun unsubscribe(channelId: String) {
        viewModelScope.launch { repo.unsubscribe(channelId) }
    }

    /** Group names in use, for the feed filter and the picker. */
    val groups: StateFlow<List<String>> = subscriptions
        .map { list -> list.map { it.groupName }.filter { it.isNotBlank() }.distinct().sortedBy { it.lowercase() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setGroup(channelId: String, groupName: String) {
        viewModelScope.launch { repo.setGroup(channelId, groupName) }
    }

    fun setAutoDownload(channelId: String, enabled: Boolean) {
        viewModelScope.launch { repo.setAutoDownload(channelId, enabled) }
    }

    fun setNotify(channelId: String, notify: Boolean) {
        viewModelScope.launch { repo.setNotify(channelId, notify) }
    }

    fun clearMessage() {
        _message.value = null
    }
}
