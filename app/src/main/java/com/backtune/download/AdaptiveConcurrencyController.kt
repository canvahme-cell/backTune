package com.backtune.download

/**
 * AIMD (Additive Increase, Multiplicative Decrease) concurrency controller.
 * Starts in boost mode, steps down cleanly on throttling/timeouts, and
 * gradually ramps back up once chunks succeed consistently.
 */
class AdaptiveConcurrencyController(
    private val minConcurrency: Int = 1,
    private val maxConcurrency: Int = 6,
    initialConcurrency: Int = minOf(4, maxConcurrency),
    private val rampUpThreshold: Int = 6,
    private val stepDownFailureThreshold: Int = 2,
) {
    private var limit = initialConcurrency.coerceIn(minConcurrency, maxConcurrency)
    private var consecutiveSuccesses = 0
    private var consecutiveFailures = 0

    @Synchronized
    fun currentLimit(): Int = limit

    @Synchronized
    fun onChunkSuccess(): Int {
        consecutiveFailures = 0
        consecutiveSuccesses++
        if (limit < maxConcurrency && consecutiveSuccesses >= rampUpThreshold) {
            limit++
            consecutiveSuccesses = 0
        }
        return limit
    }

    @Synchronized
    fun onChunkFailure(): Int {
        consecutiveSuccesses = 0
        consecutiveFailures++
        if (consecutiveFailures >= stepDownFailureThreshold) {
            limit = maxOf(minConcurrency, limit / 2)
            consecutiveFailures = 0
        }
        return limit
    }
}
