package com.backtune.player

import com.backtune.data.AppSettingsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds user-toggled audio enhancements (skip silence, loudness boost)
 * shared between the UI and PlaybackService.
 */
@Singleton
class AudioEnhancementManager @Inject constructor(
    settingsManager: AppSettingsManager,
) {
    private val _skipSilence = MutableStateFlow(settingsManager.settings.value.defaultSkipSilence)
    val skipSilence: StateFlow<Boolean> = _skipSilence.asStateFlow()

    private val _volumeBoost = MutableStateFlow(settingsManager.settings.value.defaultVolumeBoost)
    val volumeBoost: StateFlow<Boolean> = _volumeBoost.asStateFlow()

    fun setSkipSilence(enabled: Boolean) {
        _skipSilence.value = enabled
    }

    fun setVolumeBoost(enabled: Boolean) {
        _volumeBoost.value = enabled
    }
}
