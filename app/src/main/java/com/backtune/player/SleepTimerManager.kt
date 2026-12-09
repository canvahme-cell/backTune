package com.backtune.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SleepTimerState {
    data object Off : SleepTimerState
    data class Countdown(val remainingMs: Long) : SleepTimerState
    data object EndOfTrack : SleepTimerState
}

/**
 * App-wide sleep timer supporting both timed countdowns (with smooth fade-out)
 * and "end of current track" pause.
 */
@Singleton
class SleepTimerManager @Inject constructor() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timerJob: Job? = null

    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    /** Emits volume factor (1.0f down to 0.0f) during the final 5 seconds. */
    private val _fadeVolume = MutableSharedFlow<Float>(extraBufferCapacity = 16)
    val fadeVolume: SharedFlow<Float> = _fadeVolume.asSharedFlow()

    private val _expired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val expired: SharedFlow<Unit> = _expired.asSharedFlow()

    fun start(minutes: Int) {
        timerJob?.cancel()
        if (minutes <= 0) {
            _state.value = SleepTimerState.Off
            return
        }
        val endTimeMs = System.currentTimeMillis() + minutes * 60_000L
        timerJob = scope.launch {
            while (true) {
                val left = endTimeMs - System.currentTimeMillis()
                if (left <= 0L) {
                    _state.value = SleepTimerState.Off
                    _expired.tryEmit(Unit)
                    break
                }
                _state.value = SleepTimerState.Countdown(left)
                if (left <= FADE_DURATION_MS) {
                    val fraction = (left.toFloat() / FADE_DURATION_MS.toFloat()).coerceIn(0.05f, 1f)
                    _fadeVolume.tryEmit(fraction)
                }
                delay(if (left <= FADE_DURATION_MS) 250L else 1_000L)
            }
        }
    }

    fun startEndOfTrack() {
        timerJob?.cancel()
        timerJob = null
        _state.value = SleepTimerState.EndOfTrack
    }

    fun consumeEndOfTrackIfActive(): Boolean {
        if (_state.value != SleepTimerState.EndOfTrack) return false
        _state.value = SleepTimerState.Off
        return true
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _state.value = SleepTimerState.Off
        _fadeVolume.tryEmit(1.0f)
    }

    private companion object {
        const val FADE_DURATION_MS = 5_000L
    }
}
