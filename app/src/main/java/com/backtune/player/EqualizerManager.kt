package com.backtune.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class EqPreset(val label: String, val bandsMb: List<Int>, val bassStrength: Int) {
    FLAT("Flat", listOf(0, 0, 0, 0, 0), 0),
    VOCAL("Vocal / Bayan", listOf(-200, 150, 450, 350, 100), 100),
    BASS("Bass Boost", listOf(550, 350, 0, -100, 100), 650),
    PODCAST("Podcast", listOf(-300, 100, 500, 400, 150), 0),
    TREBLE("Bright", listOf(-100, 0, 150, 400, 550), 100),
    CUSTOM("Custom", listOf(0, 0, 0, 0, 0), 0),
}

data class EqualizerUiState(
    val enabled: Boolean = false,
    val preset: EqPreset = EqPreset.FLAT,
    val bandLevelsMb: List<Int> = EqPreset.FLAT.bandsMb,
    val bandLabelsHz: List<String> = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz"),
    val minLevelMb: Int = -1500,
    val maxLevelMb: Int = 1500,
    val bassBoostStrength: Int = 0,
)

@Singleton
class EqualizerManager @Inject constructor() {

    private val _state = MutableStateFlow(EqualizerUiState())
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(enabled = enabled)
    }

    fun selectPreset(preset: EqPreset) {
        if (preset == EqPreset.CUSTOM) {
            _state.value = _state.value.copy(enabled = true, preset = EqPreset.CUSTOM)
            return
        }
        val count = _state.value.bandLevelsMb.size
        val levels = List(count) { idx ->
            preset.bandsMb.getOrElse(idx) { 0 }
                .coerceIn(_state.value.minLevelMb, _state.value.maxLevelMb)
        }
        _state.value = _state.value.copy(
            enabled = preset != EqPreset.FLAT || _state.value.bassBoostStrength > 0,
            preset = preset,
            bandLevelsMb = levels,
            bassBoostStrength = preset.bassStrength,
        )
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val current = _state.value.bandLevelsMb.toMutableList()
        if (bandIndex !in current.indices) return
        current[bandIndex] = levelMb.coerceIn(_state.value.minLevelMb, _state.value.maxLevelMb)
        _state.value = _state.value.copy(
            enabled = true,
            preset = EqPreset.CUSTOM,
            bandLevelsMb = current,
        )
    }

    fun setBassBoost(strength: Int) {
        _state.value = _state.value.copy(
            enabled = true,
            preset = EqPreset.CUSTOM,
            bassBoostStrength = strength.coerceIn(0, 1000),
        )
    }

    fun configureHardwareRanges(
        bandLabels: List<String>,
        minMb: Int,
        maxMb: Int,
    ) {
        if (bandLabels.isEmpty()) return
        val current = _state.value
        val resized = List(bandLabels.size) { idx ->
            current.bandLevelsMb.getOrElse(idx) { 0 }.coerceIn(minMb, maxMb)
        }
        _state.value = current.copy(
            bandLabelsHz = bandLabels,
            minLevelMb = minMb,
            maxLevelMb = maxMb,
            bandLevelsMb = resized,
        )
    }
}
