package com.backtune.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.core.AvailableUpdate
import com.backtune.core.UpdateChecker
import com.backtune.data.AppSettingsManager
import com.backtune.extraction.UrlNormalizer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where an app shortcut, notification or deep link wants to go. */
enum class NavRequest { FEED, SEARCH, LIBRARY, PASTE_AND_PLAY }

@HiltViewModel
class MainViewModel @Inject constructor(
    private val updateChecker: UpdateChecker,
    private val settingsManager: AppSettingsManager,
) : ViewModel() {

    private val _pendingUrl = MutableStateFlow<String?>(null)
    val pendingUrl: StateFlow<String?> = _pendingUrl.asStateFlow()

    private val _navRequest = MutableStateFlow<NavRequest?>(null)
    val navRequest: StateFlow<NavRequest?> = _navRequest.asStateFlow()

    private val _update = MutableStateFlow<AvailableUpdate?>(null)
    val update: StateFlow<AvailableUpdate?> = _update.asStateFlow()

    private val _checkingUpdate = MutableStateFlow(false)
    val checkingUpdate: StateFlow<Boolean> = _checkingUpdate.asStateFlow()

    /** Result of a manual check: true = up to date. Null while none was run. */
    private val _upToDate = MutableStateFlow<Boolean?>(null)
    val upToDate: StateFlow<Boolean?> = _upToDate.asStateFlow()

    val updatesConfigured: Boolean get() = updateChecker.isConfigured

    init {
        val s = settingsManager.settings.value
        if (s.checkForUpdates && System.currentTimeMillis() - s.lastUpdateCheckMs > DAY_MS) {
            checkForUpdate(manual = false)
        }
    }

    /** Extracts the first http URL from arbitrary shared text. */
    fun submitPendingUrl(text: String) {
        _pendingUrl.value = UrlNormalizer.normalize(text)
    }

    fun clearPendingUrl() {
        _pendingUrl.value = null
    }

    fun requestNavigation(request: NavRequest) {
        _navRequest.value = request
    }

    fun clearNavRequest() {
        _navRequest.value = null
    }

    fun checkForUpdate(manual: Boolean = true) {
        if (_checkingUpdate.value) return
        _checkingUpdate.value = true
        viewModelScope.launch {
            val found = updateChecker.check()
            settingsManager.setLastUpdateCheck(System.currentTimeMillis())
            _update.value = found
            if (manual) _upToDate.value = found == null
            _checkingUpdate.value = false
        }
    }

    fun dismissUpdate() {
        _update.value = null
    }

    fun clearUpToDate() {
        _upToDate.value = null
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
