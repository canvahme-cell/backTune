package com.backtune.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLogicTest {

    @Test
    fun `next index advances`() {
        assertEquals(1, PlayerLogic.nextIndex(0, 3))
        assertEquals(2, PlayerLogic.nextIndex(1, 3))
        assertNull(PlayerLogic.nextIndex(2, 3))
        assertNull(PlayerLogic.nextIndex(-1, 3))
    }

    @Test
    fun `previous index steps back`() {
        assertEquals(0, PlayerLogic.previousIndex(1, 3))
        assertEquals(1, PlayerLogic.previousIndex(2, 3))
        assertNull(PlayerLogic.previousIndex(0, 3))
    }

    @Test
    fun `previous restarts after threshold`() {
        assertTrue(PlayerLogic.previousShouldRestart(5000))
        assertFalse(PlayerLogic.previousShouldRestart(1000))
    }

    @Test
    fun `clamp index`() {
        assertEquals(0, PlayerLogic.clampIndex(-5, 3))
        assertEquals(2, PlayerLogic.clampIndex(9, 3))
        assertEquals(0, PlayerLogic.clampIndex(0, 0))
    }
}
