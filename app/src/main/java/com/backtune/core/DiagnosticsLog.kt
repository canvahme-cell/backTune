package com.backtune.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.PrintWriter
import java.io.StringWriter
import javax.inject.Inject
import javax.inject.Singleton

data class DiagnosticEntry(
    val timestampMs: Long,
    val sourceUrl: String,
    val kind: AppErrorKind,
    val message: String?,
    val stackTrace: String?,
)

@Singleton
class DiagnosticsLog @Inject constructor() {

    private val _lastFailure = MutableStateFlow<DiagnosticEntry?>(null)
    val lastFailure: StateFlow<DiagnosticEntry?> = _lastFailure.asStateFlow()

    fun record(sourceUrl: String, error: AppError) {
        _lastFailure.value = DiagnosticEntry(
            timestampMs = System.currentTimeMillis(),
            sourceUrl = sourceUrl,
            kind = error.kind,
            message = error.message,
            stackTrace = error.cause?.let { throwable ->
                StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()
            },
        )
    }

    fun clear() {
        _lastFailure.value = null
    }
}
