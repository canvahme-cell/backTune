package com.backtune.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.core.AppError
import com.backtune.core.AppResult
import com.backtune.data.AppSettingsManager
import com.backtune.data.db.SubscriptionDao
import com.backtune.data.model.SearchHistoryEntity
import com.backtune.extraction.newpipe.BrowseItem
import com.backtune.extraction.newpipe.KioskSummary
import com.backtune.extraction.newpipe.PageToken
import com.backtune.extraction.newpipe.SearchFilter
import com.backtune.extraction.newpipe.YouTubeBrowser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val submittedQuery: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val results: List<BrowseItem> = emptyList(),
    val next: PageToken? = null,
    val correctedQuery: String? = null,
    val error: AppError? = null,
    val hasSearched: Boolean = false,
    val suggestions: List<String> = emptyList(),
)

data class ExploreUiState(
    val kiosks: List<KioskSummary> = emptyList(),
    val selectedKiosk: String? = null,
    val items: List<BrowseItem> = emptyList(),
    val next: PageToken? = null,
    /** More can be loaded (for "All" this spans several keyword searches). */
    val canLoadMore: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: AppError? = null,
)

/** Explore tab: YouTube search (filters, suggestions, history, paging) and trending charts. */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val browser: YouTubeBrowser,
    private val subscriptionDao: SubscriptionDao,
    private val settingsManager: AppSettingsManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _explore = MutableStateFlow(ExploreUiState())
    val explore: StateFlow<ExploreUiState> = _explore.asStateFlow()

    /** Language of the last voice search, offered first next time. */
    val voiceBengali: Boolean get() = settingsManager.settings.value.voiceSearchBengali
    fun setVoiceBengali(bengali: Boolean) = settingsManager.setVoiceSearchBengali(bengali)

    val history: StateFlow<List<SearchHistoryEntity>> = subscriptionDao.observeSearchHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var suggestJob: Job? = null
    private var searchJob: Job? = null

    // Declared before init: loadKiosks() uses it right away.
    /** First page of each chart, so switching chips is instant. */
    private val kioskCache = mutableMapOf<String, com.backtune.extraction.newpipe.BrowsePage>()


    fun onQueryChange(q: String) {
        _uiState.value = _uiState.value.copy(query = q, error = null)
        suggestJob?.cancel()
        if (q.isBlank()) {
            _uiState.value = _uiState.value.copy(suggestions = emptyList())
            return
        }
        suggestJob = viewModelScope.launch {
            delay(250)
            val list = browser.suggestions(q.trim())
            if (_uiState.value.query == q) _uiState.value = _uiState.value.copy(suggestions = list)
        }
    }

    fun search(query: String = _uiState.value.query) {
        val q = query.trim()
        if (q.isBlank()) return
        suggestJob?.cancel()
        searchJob?.cancel()
        _uiState.value = _uiState.value.copy(
            query = q,
            submittedQuery = q,
            isSearching = true,
            error = null,
            suggestions = emptyList(),
            results = emptyList(),
            next = null,
            correctedQuery = null,
        )
        if (settingsManager.settings.value.saveSearchHistory) {
            viewModelScope.launch { subscriptionDao.upsertSearch(SearchHistoryEntity(q)) }
        }
        searchJob = viewModelScope.launch {
            when (val res = browser.search(q, _uiState.value.filter)) {
                is AppResult.Success -> _uiState.value = _uiState.value.copy(
                    isSearching = false,
                    hasSearched = true,
                    results = res.value.items,
                    next = res.value.next,
                    correctedQuery = res.value.correctedQuery,
                )
                is AppResult.Failure -> _uiState.value = _uiState.value.copy(
                    isSearching = false,
                    hasSearched = true,
                    error = res.error,
                )
            }
        }
    }

    fun setFilter(filter: SearchFilter) {
        if (filter == _uiState.value.filter) return
        _uiState.value = _uiState.value.copy(filter = filter)
        if (_uiState.value.submittedQuery.isNotBlank()) search(_uiState.value.submittedQuery)
    }

    fun loadMore() {
        val st = _uiState.value
        val token = st.next ?: return
        if (st.isLoadingMore || st.isSearching) return
        _uiState.value = st.copy(isLoadingMore = true)
        viewModelScope.launch {
            val res = browser.more(token)
            val cur = _uiState.value
            _uiState.value = when (res) {
                is AppResult.Success -> cur.copy(
                    isLoadingMore = false,
                    results = (cur.results + res.value.items).distinctBy { it.url },
                    next = res.value.next,
                )
                is AppResult.Failure -> cur.copy(isLoadingMore = false, next = null)
            }
        }
    }

    /** Back to the Explore/trending view. */
    fun clearSearch() {
        searchJob?.cancel()
        _uiState.value = SearchUiState(filter = _uiState.value.filter)
    }

    fun removeHistory(query: String) {
        viewModelScope.launch { subscriptionDao.deleteSearch(query) }
    }

    fun clearHistory() {
        viewModelScope.launch { subscriptionDao.clearSearchHistory() }
    }

    // ---- Explore: "All", keyword chips, working charts ----

    private var keywords: List<String> = settingsManager.settings.value.exploreKeywords
    private var workingCharts: List<String> = emptyList()

    /** Next page of each keyword search, used to keep "All" going. */
    private val allTokens = LinkedHashMap<String, PageToken>()
    private var keywordsJob: Job? = null

    private fun chipIds() = listOf(ALL) + keywords.map { KW + it } + workingCharts

    /**
     * Chips: "All" (selected by default, mixes every keyword), one per
     * keyword, then YouTube charts that currently work. Charts are probed in
     * parallel and dropped if they fail or come back empty: YouTube changes or
     * retires them, and a chip that only shows an error is worse than none.
     */
    private fun loadKiosks() {
        kioskCache.clear()
        allTokens.clear()
        _explore.value = ExploreUiState(kiosks = chipIds().map(::KioskSummary))
        selectKiosk(ALL)
        viewModelScope.launch {
            val ids = browser.kiosks().map { it.id }.sortedBy(::kioskOrder)
            val results = coroutineScope {
                ids.map { id -> async { id to browser.kiosk(id) } }.awaitAll()
            }
            results.forEach { (id, res) ->
                if (res is AppResult.Success && res.value.items.isNotEmpty()) kioskCache[id] = res.value
            }
            workingCharts = ids.filter { it in kioskCache }
            _explore.value = _explore.value.copy(kiosks = chipIds().map(::KioskSummary))
        }
        if (keywordsJob == null) keywordsJob = viewModelScope.launch {
            // Keywords edited in Settings: rebuild chips and reload what's shown.
            settingsManager.settings.map { it.exploreKeywords }.distinctUntilChanged().drop(1).collect { list ->
                keywords = list
                kioskCache.keys.removeAll { it == ALL || it.startsWith(KW) }
                allTokens.clear()
                _explore.value = _explore.value.copy(kiosks = chipIds().map(::KioskSummary))
                val selected = _explore.value.selectedKiosk
                selectKiosk(if (selected == null || selected !in chipIds()) ALL else selected)
            }
        }
    }

    fun selectKiosk(id: String) {
        kioskCache[id]?.let { page ->
            _explore.value = _explore.value.copy(
                selectedKiosk = id,
                isLoading = false,
                error = null,
                items = page.items,
                next = page.next,
                canLoadMore = if (id == ALL) allTokens.isNotEmpty() else page.next != null,
            )
            return
        }
        _explore.value = _explore.value.copy(
            selectedKiosk = id, isLoading = true, error = null, items = emptyList(), next = null, canLoadMore = false,
        )
        viewModelScope.launch {
            val res = when {
                id == ALL -> loadAll()
                id.startsWith(KW) -> browser.search(id.removePrefix(KW), SearchFilter.VIDEOS)
                else -> browser.kiosk(id)
            }
            if (res is AppResult.Success && res.value.items.isNotEmpty()) kioskCache[id] = res.value
            if (_explore.value.selectedKiosk != id) return@launch
            _explore.value = when (res) {
                is AppResult.Success -> _explore.value.copy(
                    isLoading = false,
                    items = res.value.items,
                    next = res.value.next,
                    canLoadMore = if (id == ALL) allTokens.isNotEmpty() else res.value.next != null,
                )
                is AppResult.Failure -> _explore.value.copy(isLoading = false, error = res.error)
            }
        }
    }

    /** Every keyword searched in parallel and mixed round-robin. */
    private suspend fun loadAll(): AppResult<com.backtune.extraction.newpipe.BrowsePage> {
        val current = keywords
        if (current.isEmpty()) {
            return AppResult.Success(com.backtune.extraction.newpipe.BrowsePage(emptyList(), null))
        }
        val results = coroutineScope {
            current.map { kw -> async { kw to browser.search(kw, SearchFilter.VIDEOS) } }.awaitAll()
        }
        allTokens.clear()
        val lists = results.mapNotNull { (kw, res) ->
            (res as? AppResult.Success)?.value?.let { page ->
                kioskCache[KW + kw] = page
                page.next?.let { allTokens[kw] = it }
                page.items
            }
        }
        if (lists.isEmpty()) {
            return results.firstNotNullOf { it.second as? AppResult.Failure }
        }
        val mixed = com.backtune.data.RecommendationRepository.interleave(lists).distinctBy { it.url }
        return AppResult.Success(com.backtune.extraction.newpipe.BrowsePage(mixed, null))
    }

    fun retryKiosks() = loadKiosks()

    fun loadMoreKiosk() {
        val st = _explore.value
        if (!st.canLoadMore || st.isLoadingMore || st.isLoading) return
        val id = st.selectedKiosk ?: return
        _explore.value = st.copy(isLoadingMore = true)
        viewModelScope.launch {
            val newItems: List<BrowseItem>
            var next: PageToken? = null
            if (id == ALL) {
                // Next page from two keywords at a time, taking turns.
                val batch = allTokens.entries.take(2).map { it.key to it.value }
                batch.forEach { allTokens.remove(it.first) }
                val pages = coroutineScope {
                    batch.map { (kw, token) -> async { kw to browser.more(token) } }.awaitAll()
                }
                newItems = com.backtune.data.RecommendationRepository.interleave(
                    pages.mapNotNull { (kw, res) ->
                        (res as? AppResult.Success)?.value?.let { page ->
                            page.next?.let { allTokens[kw] = it }
                            page.items
                        }
                    }
                )
            } else {
                val token = st.next
                val res = if (token != null) browser.more(token) else null
                newItems = (res as? AppResult.Success)?.value?.items.orEmpty()
                next = (res as? AppResult.Success)?.value?.next
            }
            val cur = _explore.value
            if (cur.selectedKiosk != id) return@launch
            val merged = (cur.items + newItems).distinctBy { it.url }
            _explore.value = cur.copy(
                isLoadingMore = false,
                items = merged,
                next = next,
                canLoadMore = if (id == ALL) allTokens.isNotEmpty() else next != null,
            )
            kioskCache[id] = com.backtune.extraction.newpipe.BrowsePage(merged, next)
        }
    }

    companion object {
        const val ALL = "all"
        const val KW = "kw:"
    }

    private fun kioskOrder(id: String): Int {
        val lower = id.lowercase()
        return when {
            "music" in lower -> 0
            lower == "trending" -> 1
            "podcast" in lower -> 2
            "live" in lower -> 3
            "gaming" in lower -> 4
            else -> 5
        }
    }

    // Last in the class: everything loadKiosks() touches is initialised by now.
    init {
        loadKiosks()
    }
}
