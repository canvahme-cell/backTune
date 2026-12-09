package com.backtune.player

/**
 * Pure next/previous/position calculations over a queue. No Android or
 * player deps so it is fully unit-testable.
 */
object PlayerLogic {

    /** Index of the next track, or null when at the end (no wrap). */
    fun nextIndex(currentIndex: Int, size: Int): Int? =
        if (currentIndex in 0 until size - 1) currentIndex + 1 else null

    /** Index of the previous track, or null when at the start (no wrap). */
    fun previousIndex(currentIndex: Int, size: Int): Int? =
        if (currentIndex in 1 until size) currentIndex - 1 else null

    /**
     * Whether a "previous" press should restart the current track rather than
     * move back. Mirrors common player UX: within the first [thresholdMs],
     * go to the previous track; after it, restart the current one.
     */
    fun previousShouldRestart(positionMs: Long, thresholdMs: Long = 3_000L): Boolean =
        positionMs > thresholdMs

    fun clampIndex(index: Int, size: Int): Int =
        if (size == 0) 0 else index.coerceIn(0, size - 1)

    /**
     * Returns the position to resume from, or 0 if the track was barely started
     * or already near the end.
     */
    fun smartResumePositionMs(resumePositionMs: Long, durationMs: Long): Long {
        if (resumePositionMs < 3_000L) return 0L
        if (durationMs > 15_000L && resumePositionMs >= durationMs - 10_000L) return 0L
        return resumePositionMs
    }
}
