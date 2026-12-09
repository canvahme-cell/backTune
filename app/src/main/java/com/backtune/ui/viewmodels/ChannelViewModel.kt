package com.backtune.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.core.AppError
import com.backtune.core.AppResult
import com.backtune.data.subscriptions.SubscriptionRepository
import com.backtune.extraction.newpipe.BrowseItem
import com.backtune.extraction.newpipe.ChannelDetails
import com.backtune.extraction.newpipe.ContentKind
import com.backtune.extraction.newpipe.PageToken
import com.backtune.extraction.newpipe.YouTubeBrowser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChannelUiState(
    val details: ChannelDetails? = null,
    val videos: List<BrowseItem> = emptyList(),
    val next: PageToken? = null,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: AppError? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChannelViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val browser: YouTubeBrowser,
    private val subscriptions: SubscriptionRepository,
) : ViewModel() {

    private val url: String = savedState.get<String>("url").orEmpty()

    private val _ui = MutableStateFlow(ChannelUiState())
    val ui: StateFlow<ChannelUiState> = _ui.asStateFlow()

    val isSubscribed: StateFlow<Boolean> = _ui
        .map { it.details?.channelId }
        .filterNotNull()
        .flatMapLatest { subscriptions.observeIsSubscribed(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        load()
    }

    fun load() {
        _ui.value = _ui.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            when (val res = browser.channel(url)) {
                is AppResult.Success -> {
                    val d = res.value
                    _ui.value = ChannelUiState(
                        details = d,
                        videos = d.videos.items.filter { it.kind == ContentKind.VIDEO },
                        next = d.videos.next,
                        isLoading = false,
                    )
                    // Imported subscriptions have no picture until the channel is opened.
                    subscriptions.updateAvatar(d.channelId, d.avatarUrl)
                }
                is AppResult.Failure -> _ui.value = _ui.value.copy(isLoading = false, error = res.error)
            }
        }
    }

    fun loadMore() {
        val st = _ui.value
        val token = st.next ?: return
        if (st.isLoadingMore) return
        _ui.value = st.copy(isLoadingMore = true)
        viewModelScope.launch {
            val res = browser.more(token)
            val cur = _ui.value
            _ui.value = when (res) {
                is AppResult.Success -> cur.copy(
                    isLoadingMore = false,
                    videos = (cur.videos + res.value.items.filter { it.kind == ContentKind.VIDEO }).distinctBy { it.url },
                    next = res.value.next,
                )
                is AppResult.Failure -> cur.copy(isLoadingMore = false, next = null)
            }
        }
    }

    fun toggleSubscribe() {
        val d = _ui.value.details ?: return
        viewModelScope.launch {
            if (isSubscribed.value) subscriptions.unsubscribe(d.channelId)
            else subscriptions.subscribe(d.channelId, d.name, d.url, d.avatarUrl)
        }
    }
}
