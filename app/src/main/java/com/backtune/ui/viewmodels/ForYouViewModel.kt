package com.backtune.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.data.RecommendationRepository
import com.backtune.extraction.SearchResultItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The full, endless "For you" list behind Home's "See all". */
@HiltViewModel
class ForYouViewModel @Inject constructor(
    private val repository: RecommendationRepository,
) : ViewModel() {

    val items: StateFlow<List<SearchResultItem>> = repository.items
    val hasMore: StateFlow<Boolean> = repository.hasMore

    private val _loadingMore = MutableStateFlow(false)
    val loadingMore: StateFlow<Boolean> = _loadingMore.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    init {
        if (repository.items.value.isEmpty()) refresh(force = false)
    }

    fun loadMore() {
        if (_loadingMore.value || _refreshing.value || !repository.hasMore.value) return
        _loadingMore.value = true
        viewModelScope.launch {
            runCatching { repository.loadMore() }
            _loadingMore.value = false
        }
    }

    fun refresh(force: Boolean = true) {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            runCatching { repository.refresh(force) }
            _refreshing.value = false
        }
    }
}
