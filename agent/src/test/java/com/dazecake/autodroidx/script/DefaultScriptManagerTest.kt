package com.dazecake.autodroidx.script

import com.dazecake.autodroidx.api.core.DefaultApiRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultScriptManagerTest {
    @Test
    fun `runtime state reports aggregate lifecycle counts`() {
        val manager = DefaultScriptManager(clock = { 100L })
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.lua"))
        manager.register(ScriptDefinition(id = "beta", entryPath = "/scripts/beta.lua", autoStart = true))
        manager.updateState("alpha", ScriptLifecycleState.LOADED)
        manager.updateState("beta", ScriptLifecycleState.RUNNING)

        val runtimeState = manager.runtimeStates().single()

        assertEquals("script_manager", runtimeState.name)
        assertTrue(runtimeState.enabled)
        assertEquals("registered=2;loading=0;loaded=1;running=1;cancelling=0;failed=0;disposed=0;facadeSnapshots=0;hostContexts=0", runtimeState.detail)
    }

    @Test
    fun `load start cancel and dispose use bridge backed lifecycle`() {
        val manager = DefaultScriptManager(
            engineBridge = FakeScriptEngineBridge(),
            clock = { 100L },
        )
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.lua"))

        val loaded = manager.loadRecord("alpha")
        val running = manager.startRecord("alpha")
        val cancelled = manager.cancelRecord("alpha")
        val disposed = manager.disposeRecord("alpha")

        assertEquals(ScriptLifecycleState.LOADED, loaded.state)
        assertEquals("loaded:/scripts/alpha.lua", loaded.detail)
        assertEquals(ScriptLifecycleState.RUNNING, running.state)
        assertEquals("started:1", running.detail)
        assertEquals(ScriptLifecycleState.CANCELLING, cancelled.state)
        assertEquals("cancelled_by_host", cancelled.detail)
        assertEquals(ScriptLifecycleState.DISPOSED, disposed.state)
        assertEquals("disposed", disposed.detail)
    }

    @Test
    fun `start builds facade snapshot from frozen registry`() {
        val registry = DefaultApiRegistry().apply { freeze() }
        val manager = DefaultScriptManager(
            engineBridge = FakeScriptEngineBridge(),
            apiRegistry = registry,
            clock = { 100L },
        )
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.lua"))

        manager.startRecord("alpha")

        val runtimeState = manager.runtimeStates().single()
        assertTrue(runtimeState.detail.orEmpty().contains("facadeSnapshots=1"))
        assertTrue(runtimeState.detail.orEmpty().contains("hostContexts=1"))
        assertNotNull(manager.status("alpha"))
    }

    @Test
    fun `session shutdown disposes active scripts`() {
        var tick = 0L
        val manager = DefaultScriptManager(
            engineBridge = FakeScriptEngineBridge(),
            clock = { ++tick },
        )
        manager.register(ScriptDefinition(id = "alpha", entryPath = "/scripts/alpha.lua"))
        manager.register(ScriptDefinition(id = "beta", entryPath = "/scripts/beta.lua"))
        manager.loadRecord("alpha")
        manager.loadRecord("beta")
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

private class FakeScriptEngineBridge : ScriptEngineBridge {
    private val entryPaths = mutableMapOf<Long, String>()
    private var nextHandle: Long = 1L

    override fun createRuntime(definition: ScriptDefinition): ScriptRuntimeHandle =
        ScriptRuntimeHandle(
            nativeHandle = nextHandle++,
            scriptId = definition.id,
            engine = definition.engine,
            backend = "lua",
        ).also { entryPaths[it.nativeHandle] = definition.entryPath }

    override fun load(runtime: ScriptRuntimeHandle): String = "loaded:${entryPaths.getValue(runtime.nativeHandle)}"

    override fun installFacade(
        runtime: ScriptRuntimeHandle,
        facadeSnapshot: ScriptFacadeSnapshot,
    ): String = "lua_facade_installed:${runtime.scriptId}:${facadeSnapshot.commands.size}"

    override fun start(runtime: ScriptRuntimeHandle): String = "started:${runtime.nativeHandle}"

    override fun cancel(runtime: ScriptRuntimeHandle): String = "cancelled_by_host"

    override fun dispose(runtime: ScriptRuntimeHandle): String = "disposed"
}
