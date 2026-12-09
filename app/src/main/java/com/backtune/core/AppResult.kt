package com.backtune.core

sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

enum class AppErrorKind {
    NETWORK,
    UNSUPPORTED_URL,
    EXTRACTION_FAILED,
    NO_AUDIO_STREAM,
    UNKNOWN,
}

data class AppError(
    val kind: AppErrorKind,
    val message: String? = null,
    val cause: Throwable? = null,
)

inline fun <T> AppResult<T>.onSuccess(block: (T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) block(value)
    return this
}

inline fun <T> AppResult<T>.onFailure(block: (AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Failure) block(error)
    return this
}
