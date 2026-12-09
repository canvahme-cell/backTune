package com.backtune.ui.viewmodels

import androidx.lifecycle.ViewModel
import com.backtune.core.DiagnosticEntry
import com.backtune.core.DiagnosticsLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val diagnosticsLog: DiagnosticsLog,
) : ViewModel() {

    val lastFailure: StateFlow<DiagnosticEntry?> = diagnosticsLog.lastFailure

    fun clear() = diagnosticsLog.clear()
}
