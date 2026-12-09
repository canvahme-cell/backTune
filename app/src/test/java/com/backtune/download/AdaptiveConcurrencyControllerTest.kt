package com.backtune.download

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveConcurrencyControllerTest {

    @Test
    fun `steps down multiplicatively after consecutive failures and ramps back up`() {
        val controller = AdaptiveConcurrencyController(
            minConcurrency = 1,
            maxConcurrency = 6,
            initialConcurrency = 6,
            rampUpThreshold = 3,
            stepDownFailureThreshold = 2,
        )

        assertEquals(6, controller.currentLimit())

        // Single failure keeps limit steady
        assertEquals(6, controller.onChunkFailure())
        // Second consecutive failure halves concurrency (6 -> 3)
        assertEquals(3, controller.onChunkFailure())

        // Successes reset failure streak and ramp up after threshold (3 -> 4)
        assertEquals(3, controller.onChunkSuccess())
        assertEquals(3, controller.onChunkSuccess())
        assertEquals(4, controller.onChunkSuccess())
    }

    @Test
    fun `never drops below minConcurrency or exceeds maxConcurrency`() {
        val controller = AdaptiveConcurrencyController(
            minConcurrency = 1,
            maxConcurrency = 2,
            initialConcurrency = 1,
            rampUpThreshold = 2,
            stepDownFailureThreshold = 1,
        )

        assertEquals(1, controller.onChunkFailure())
        assertEquals(1, controller.onChunkSuccess())
        assertEquals(2, controller.onChunkSuccess())
        assertEquals(2, controller.onChunkSuccess())
        assertEquals(2, controller.onChunkSuccess())
    }
}
