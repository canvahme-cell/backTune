package com.backtune.player

data class SimpleTrack(
    val id: String,
    val title: String,
    val author: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val streamUrl: String,
    val mimeType: String,
    val sourceUrl: String,
    val resumePositionMs: Long = 0L,
)
