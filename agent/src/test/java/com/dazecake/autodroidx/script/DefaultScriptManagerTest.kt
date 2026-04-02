package com.dazecake.autodroidx.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultScriptManagerTest {
    @Test
    fun `runtime state reports aggregate lifecycle counts`() {
        val manager = DefaultScriptManager(clock = { 100L })
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.js"))
        manager.register(ScriptDefinition(id = "beta", entryPath = "/scripts/beta.js", autoStart = true))
        manager.updateState("alpha", ScriptLifecycleState.LOADED)
        manager.updateState("beta", ScriptLifecycleState.RUNNING)

        val runtimeState = manager.runtimeStates().single()

        assertEquals("script_manager", runtimeState.name)
        assertTrue(runtimeState.enabled)
        assertEquals("registered=2;loaded=1;initialized=0;running=1;failed=0", runtimeState.detail)
    }

    @Test
    fun `session shutdown disposes active scripts`() {
        var tick = 0L
        val manager = DefaultScriptManager(clock = { ++tick })
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.js"))
        manager.register(ScriptDefinition(id = "beta", entryPath = "/scripts/beta.js"))
        manager.updateState("alpha", ScriptLifecycleState.RUNNING)
        manager.updateState("beta", ScriptLifecycleState.FAILED, detail = "engine_crash")

        manager.onSessionShutdown()

        val snapshot = manager.rawSnapshot().associateBy { it.definition.id }
        assertEquals(ScriptLifecycleState.DISPOSED, snapshot.getValue("alpha").state)
        assertEquals("session_shutdown", snapshot.getValue("alpha").detail)
        assertEquals(ScriptLifecycleState.DISPOSED, snapshot.getValue("beta").state)
        assertEquals("session_shutdown", snapshot.getValue("beta").detail)
    }
}
