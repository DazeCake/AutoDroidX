package com.dazecake.autodroidx.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingPolicyTest {
    @Test
    fun `root tap provider order prefers synchronous uinput by default`() {
        val providers = RoutingPolicy.RootTapProviderOrder.PERFORMANCE_DESCENDING

        assertEquals("root_uinput_direct", providers.first())
        assertTrue(providers.contains("root_evdev_direct"))
        assertTrue(providers.contains("root_uinput_direct_async"))
    }
}
