package com.dazecake.autodroidx.runtime.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class AtomicVisionRuntimeStrategyTest {
    @Test
    fun `normalizeAtomicWaitStrategy defaults to full frame`() {
        assertEquals(ATOMIC_WAIT_STRATEGY_FULL_FRAME, normalizeAtomicWaitStrategy(null))
        assertEquals(ATOMIC_WAIT_STRATEGY_FULL_FRAME, normalizeAtomicWaitStrategy(""))
        assertEquals(ATOMIC_WAIT_STRATEGY_FULL_FRAME, normalizeAtomicWaitStrategy("auto"))
        assertEquals(ATOMIC_WAIT_STRATEGY_FULL_FRAME, normalizeAtomicWaitStrategy("full-frame"))
        assertEquals(ATOMIC_WAIT_STRATEGY_FULL_FRAME, normalizeAtomicWaitStrategy("unexpected"))
    }

    @Test
    fun `normalizeAtomicWaitStrategy preserves roi`() {
        assertEquals(ATOMIC_WAIT_STRATEGY_ROI, normalizeAtomicWaitStrategy("roi"))
        assertEquals(ATOMIC_WAIT_STRATEGY_ROI, normalizeAtomicWaitStrategy(" ROI "))
    }
}
