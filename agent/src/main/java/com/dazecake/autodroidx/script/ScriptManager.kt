package com.dazecake.autodroidx.script

import com.dazecake.autodroidx.session.SessionRuntimeState
import com.dazecake.autodroidx.session.SessionScriptDefinition
import com.dazecake.autodroidx.session.SessionScriptRecord
import com.dazecake.autodroidx.session.ScriptManager

enum class ScriptLifecycleState {
    REGISTERED,
    LOADED,
    INITIALIZED,
    RUNNING,
    CANCELLED,
    DISPOSED,
    FAILED,
}

data class ScriptDefinition(
    val id: String,
    val entryPath: String,
    val engine: String = "scriptx",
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
    private val clock: () -> Long = { System.currentTimeMillis() },
) : ScriptManager {
    private val scripts = LinkedHashMap<String, ScriptRecord>()

    init {
        definitions.forEach(::register)
    }

    @Synchronized
    fun register(definition: ScriptDefinition): ScriptRecord {
        require(definition.id.isNotBlank()) { "Script id must not be blank." }
        require(definition.entryPath.isNotBlank()) { "Script entryPath must not be blank." }
        val record = ScriptRecord(
            definition = definition,
            state = ScriptLifecycleState.REGISTERED,
            detail = if (definition.autoStart) "auto_start" else null,
            updatedAtEpochMs = clock(),
        )
        scripts[definition.id] = record
        return record
    }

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
    fun updateState(
        scriptId: String,
        state: ScriptLifecycleState,
        detail: String? = null,
    ): ScriptRecord {
        val current = scripts[scriptId] ?: error("Unknown script: $scriptId")
        val next = current.copy(
            state = state,
            detail = detail,
            updatedAtEpochMs = clock(),
        )
        scripts[scriptId] = next
        return next
    }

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
    fun rawSnapshot(): List<ScriptRecord> = scripts.values.toList()

    @Synchronized
    override fun snapshot(): List<SessionScriptRecord> = scripts.values.map { it.toSessionRecord() }

    @Synchronized
    override fun runtimeStates(): List<SessionRuntimeState> {
        val total = scripts.size
        val running = scripts.values.count { it.state == ScriptLifecycleState.RUNNING }
        val initialized = scripts.values.count { it.state == ScriptLifecycleState.INITIALIZED }
        val loaded = scripts.values.count { it.state == ScriptLifecycleState.LOADED }
        val failed = scripts.values.count { it.state == ScriptLifecycleState.FAILED }
        return listOf(
            SessionRuntimeState(
                name = "script_manager",
                enabled = true,
                detail = "registered=$total;loaded=$loaded;initialized=$initialized;running=$running;failed=$failed",
            )
        )
    }

    @Synchronized
    override fun onSessionShutdown() {
        scripts.replaceAll { _, record ->
            when (record.state) {
                ScriptLifecycleState.LOADED,
                ScriptLifecycleState.INITIALIZED,
                ScriptLifecycleState.RUNNING,
                ScriptLifecycleState.CANCELLED,
                ScriptLifecycleState.FAILED,
                -> record.copy(
                    state = ScriptLifecycleState.DISPOSED,
                    detail = "session_shutdown",
                    updatedAtEpochMs = clock(),
                )
                else -> record
            }
        }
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
    "loaded" -> ScriptLifecycleState.LOADED
    "initialized" -> ScriptLifecycleState.INITIALIZED
    "running" -> ScriptLifecycleState.RUNNING
    "cancelled" -> ScriptLifecycleState.CANCELLED
    "disposed" -> ScriptLifecycleState.DISPOSED
    "failed" -> ScriptLifecycleState.FAILED
    else -> error("Unsupported script state: $this")
}
