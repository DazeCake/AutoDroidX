package com.dazecake.autodroidx.script

import com.dazecake.autodroidx.api.core.ApiRegistry
import com.dazecake.autodroidx.api.core.NoopApiRegistry
import com.dazecake.autodroidx.session.SessionRuntimeState
import com.dazecake.autodroidx.session.SessionScriptDefinition
import com.dazecake.autodroidx.session.SessionScriptRecord
import com.dazecake.autodroidx.session.ScriptManager

enum class ScriptLifecycleState {
    REGISTERED,
    LOADING,
    LOADED,
    INITIALIZING,
    INITIALIZED,
    STARTING,
    RUNNING,
    COMPLETED,
    CANCELLING,
    CANCELLED,
    DISPOSING,
    DISPOSED,
    FAILED,
}

data class ScriptDefinition(
    val id: String,
    val entryPath: String,
    val engine: String = NativeLuaScriptEngineBridge.LUA_ENGINE,
    val autoStart: Boolean = false,
)

data class ScriptRecord(
    val definition: ScriptDefinition,
    val state: ScriptLifecycleState,
    val detail: String? = null,
    val updatedAtEpochMs: Long,
)

class DefaultScriptManager(
    definitions: List<ScriptDefinition> = emptyList(),
    engineBridge: ScriptEngineBridge = NoopScriptEngineBridge,
    apiRegistry: ApiRegistry = NoopApiRegistry,
    clock: () -> Long = { System.currentTimeMillis() },
) : ScriptManager {
    private val runtimeService = ScriptRuntimeService(
        engineBridge = engineBridge,
        apiRegistryProvider = { apiRegistry },
        clock = clock,
    )

    init {
        definitions.forEach(::register)
    }

    @Synchronized
    fun register(definition: ScriptDefinition): ScriptRecord =
        runtimeService.register(definition)

    @Synchronized
    override fun register(definition: SessionScriptDefinition): SessionScriptRecord =
        register(
            ScriptDefinition(
                id = definition.id,
                entryPath = definition.entryPath,
                engine = definition.engine,
                autoStart = definition.autoStart,
            )
        ).toSessionRecord()

    @Synchronized
    fun statusRecord(scriptId: String): ScriptRecord = runtimeService.status(scriptId)

    @Synchronized
    override fun status(scriptId: String): SessionScriptRecord = statusRecord(scriptId).toSessionRecord()

    @Synchronized
    fun loadRecord(scriptId: String): ScriptRecord = runtimeService.load(scriptId)

    @Synchronized
    override fun load(scriptId: String): SessionScriptRecord = loadRecord(scriptId).toSessionRecord()

    @Synchronized
    fun startRecord(scriptId: String): ScriptRecord = runtimeService.start(scriptId)

    @Synchronized
    override fun start(scriptId: String): SessionScriptRecord = startRecord(scriptId).toSessionRecord()

    @Synchronized
    fun cancelRecord(scriptId: String): ScriptRecord = runtimeService.cancel(scriptId)

    @Synchronized
    override fun cancel(scriptId: String): SessionScriptRecord = cancelRecord(scriptId).toSessionRecord()

    @Synchronized
    fun disposeRecord(scriptId: String): ScriptRecord = runtimeService.dispose(scriptId)

    @Synchronized
    override fun dispose(scriptId: String): SessionScriptRecord = disposeRecord(scriptId).toSessionRecord()

    @Synchronized
    fun updateState(
        scriptId: String,
        state: ScriptLifecycleState,
        detail: String? = null,
    ): ScriptRecord = runtimeService.legacyUpdateState(scriptId, state, detail)

    @Synchronized
    override fun updateState(
        scriptId: String,
        state: String,
        detail: String?,
    ): SessionScriptRecord =
        updateState(
            scriptId = scriptId,
            state = state.toLifecycleState(),
            detail = detail,
        ).toSessionRecord()

    @Synchronized
    fun rawSnapshot(): List<ScriptRecord> = runtimeService.snapshot()

    @Synchronized
    override fun snapshot(): List<SessionScriptRecord> =
        runtimeService.snapshot().map { it.toSessionRecord() }

    @Synchronized
    override fun runtimeStates(): List<SessionRuntimeState> =
        listOf(
            SessionRuntimeState(
                name = "script_manager",
                enabled = true,
                detail = runtimeService.runtimeStateDetail(),
            )
        )

    @Synchronized
    override fun onSessionShutdown() {
        runtimeService.disposeAll("session_shutdown")
    }
}

private fun ScriptRecord.toSessionRecord(): SessionScriptRecord =
    SessionScriptRecord(
        id = definition.id,
        entryPath = definition.entryPath,
        engine = definition.engine,
        autoStart = definition.autoStart,
        state = state.name.lowercase(),
        detail = detail,
        updatedAtEpochMs = updatedAtEpochMs,
    )

private fun String.toLifecycleState(): ScriptLifecycleState = when (lowercase()) {
    "registered" -> ScriptLifecycleState.REGISTERED
    "loading" -> ScriptLifecycleState.LOADING
    "loaded" -> ScriptLifecycleState.LOADED
    "initializing" -> ScriptLifecycleState.INITIALIZING
    "initialized" -> ScriptLifecycleState.INITIALIZED
    "starting" -> ScriptLifecycleState.STARTING
    "running" -> ScriptLifecycleState.RUNNING
    "completed" -> ScriptLifecycleState.COMPLETED
    "cancelling" -> ScriptLifecycleState.CANCELLING
    "cancelled" -> ScriptLifecycleState.CANCELLED
    "disposing" -> ScriptLifecycleState.DISPOSING
    "disposed" -> ScriptLifecycleState.DISPOSED
    "failed" -> ScriptLifecycleState.FAILED
    else -> error("Unsupported script state: $this")
}
