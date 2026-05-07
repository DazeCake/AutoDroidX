package com.dazecake.autodroidx.session

import com.dazecake.autodroidx.runner.AgentRunner
import com.dazecake.autodroidx.runtime.AgentJsonProtocol
import com.dazecake.autodroidx.script.NativeLuaScriptEngineBridge
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.put

internal class AgentSessionManager(
    private val runner: AgentRunner,
    private val scriptManager: ScriptManager = NoopScriptManager,
    private val pluginManager: PluginManager = NoopPluginManager,
) {
    fun handle(command: String?, payload: JsonObject): SessionHandleResult {
        return when (command) {
            "ping" -> SessionHandleResult(
                response = AgentJsonProtocol.ok(
                    command = "ping",
                    payload = buildJsonObject { put("message", "pong") },
                )
            )
            "shutdown" -> {
                scriptManager.onSessionShutdown()
                pluginManager.onSessionShutdown()
                SessionHandleResult(
                    response = AgentJsonProtocol.ok(
                        command = "shutdown",
                        payload = buildJsonObject { put("accepted", true) },
                    ),
                    keepRunning = false,
                )
            }
            "script_list" -> SessionHandleResult(
                response = AgentJsonProtocol.ok(
                    command = "script_list",
                    payload = buildJsonObject {
                        putJsonArray("scripts") {
                            scriptManager.snapshot().forEach { record ->
                                add(buildJsonObject {
                                    put("id", record.id)
                                    put("entryPath", record.entryPath)
                                    put("engine", record.engine)
                                    put("autoStart", record.autoStart)
                                    put("state", record.state)
                                    record.detail?.let { put("detail", it) }
                                    put("updatedAtEpochMs", record.updatedAtEpochMs)
                                })
                            }
                        }
                    },
                )
            )
            "script_status" -> SessionHandleResult(
                response = scriptManager.status(
                    scriptId = payload.requireString("id"),
                ).toSessionResponse("script_status")
            )
            "script_register" -> SessionHandleResult(
                response = scriptManager.register(
                    definition = SessionScriptDefinition(
                        id = payload.requireString("id"),
                        entryPath = payload.requireString("entryPath"),
                        engine = payload.optionalString("engine") ?: NativeLuaScriptEngineBridge.LUA_ENGINE,
                        autoStart = payload.optionalBoolean("autoStart") ?: false,
                    )
                ).toSessionResponse("script_register")
            )
            "script_load" -> SessionHandleResult(
                response = scriptManager.load(
                    scriptId = payload.requireString("id"),
                ).toSessionResponse("script_load")
            )
            "script_start" -> SessionHandleResult(
                response = scriptManager.start(
                    scriptId = payload.requireString("id"),
                ).toSessionResponse("script_start")
            )
            "script_cancel" -> SessionHandleResult(
                response = scriptManager.cancel(
                    scriptId = payload.requireString("id"),
                ).toSessionResponse("script_cancel")
            )
            "script_dispose" -> SessionHandleResult(
                response = scriptManager.dispose(
                    scriptId = payload.requireString("id"),
                ).toSessionResponse("script_dispose")
            )
            "script_update" -> SessionHandleResult(
                response = scriptManager.updateState(
                    scriptId = payload.requireString("id"),
                    state = payload.requireString("state"),
                    detail = payload.optionalString("detail"),
                ).toSessionResponse("script_update")
            )
            "plugin_list" -> SessionHandleResult(
                response = AgentJsonProtocol.ok(
                    command = "plugin_list",
                    payload = buildJsonObject {
                        putJsonArray("plugins") {
                            pluginManager.snapshot().forEach { record ->
                                add(buildJsonObject {
                                    put("id", record.id)
                                    put("type", record.type)
                                    put("enabled", record.enabled)
                                    putJsonArray("capabilityMetadata") {
                                        record.capabilityMetadata.forEach { add(JsonPrimitive(it)) }
                                    }
                                    record.detail?.let { put("detail", it) }
                                    put("updatedAtEpochMs", record.updatedAtEpochMs)
                                })
                            }
                        }
                    },
                )
            )
            "plugin_register" -> SessionHandleResult(
                response = pluginManager.register(
                    definition = SessionPluginDefinition(
                        id = payload.requireString("id"),
                        type = payload.requireString("type"),
                        capabilityMetadata = payload.optionalStringList("capabilityMetadata"),
                    )
                ).toSessionResponse("plugin_register")
            )
            "plugin_set_enabled" -> SessionHandleResult(
                response = pluginManager.setEnabled(
                    pluginId = payload.requireString("id"),
                    enabled = payload.requireBoolean("enabled"),
                    detail = payload.optionalString("detail"),
                ).toSessionResponse("plugin_set_enabled")
            )
            null -> SessionHandleResult(response = AgentJsonProtocol.error(null, "invalid-request"))
            else -> SessionHandleResult(response = runner.run(command, payload))
        }
    }
}

data class SessionHandleResult(
    val response: String,
    val keepRunning: Boolean = true,
)

data class SessionRuntimeState(
    val name: String,
    val enabled: Boolean,
    val detail: String? = null,
)

data class SessionScriptDefinition(
    val id: String,
    val entryPath: String,
    val engine: String = NativeLuaScriptEngineBridge.LUA_ENGINE,
    val autoStart: Boolean = false,
)

data class SessionScriptRecord(
    val id: String,
    val entryPath: String,
    val engine: String,
    val autoStart: Boolean,
    val state: String,
    val detail: String? = null,
    val updatedAtEpochMs: Long,
)

data class SessionPluginDefinition(
    val id: String,
    val type: String,
    val capabilityMetadata: List<String> = emptyList(),
)

data class SessionPluginRecord(
    val id: String,
    val type: String,
    val capabilityMetadata: List<String>,
    val enabled: Boolean,
    val detail: String? = null,
    val updatedAtEpochMs: Long,
)

interface ScriptManager {
    fun register(definition: SessionScriptDefinition): SessionScriptRecord
    fun status(scriptId: String): SessionScriptRecord
    fun load(scriptId: String): SessionScriptRecord
    fun start(scriptId: String): SessionScriptRecord
    fun cancel(scriptId: String): SessionScriptRecord
    fun dispose(scriptId: String): SessionScriptRecord
    fun updateState(scriptId: String, state: String, detail: String? = null): SessionScriptRecord
    fun snapshot(): List<SessionScriptRecord>
    fun runtimeStates(): List<SessionRuntimeState>
    fun onSessionShutdown()
}

interface PluginManager {
    fun register(definition: SessionPluginDefinition): SessionPluginRecord
    fun setEnabled(pluginId: String, enabled: Boolean, detail: String? = null): SessionPluginRecord
    fun snapshot(): List<SessionPluginRecord>
    fun runtimeStates(): List<SessionRuntimeState>
    fun onSessionShutdown()
}

data object NoopScriptManager : ScriptManager {
    override fun register(definition: SessionScriptDefinition): SessionScriptRecord =
        error("Script manager is unavailable.")

    override fun status(scriptId: String): SessionScriptRecord =
        error("Script manager is unavailable.")

    override fun load(scriptId: String): SessionScriptRecord =
        error("Script manager is unavailable.")

    override fun start(scriptId: String): SessionScriptRecord =
        error("Script manager is unavailable.")

    override fun cancel(scriptId: String): SessionScriptRecord =
        error("Script manager is unavailable.")

    override fun dispose(scriptId: String): SessionScriptRecord =
        error("Script manager is unavailable.")

    override fun updateState(scriptId: String, state: String, detail: String?): SessionScriptRecord =
        error("Script manager is unavailable.")

    override fun snapshot(): List<SessionScriptRecord> = emptyList()

    override fun runtimeStates(): List<SessionRuntimeState> = emptyList()
    override fun onSessionShutdown() = Unit
}

data object NoopPluginManager : PluginManager {
    override fun register(definition: SessionPluginDefinition): SessionPluginRecord =
        error("Plugin manager is unavailable.")

    override fun setEnabled(pluginId: String, enabled: Boolean, detail: String?): SessionPluginRecord =
        error("Plugin manager is unavailable.")

    override fun snapshot(): List<SessionPluginRecord> = emptyList()

    override fun runtimeStates(): List<SessionRuntimeState> = emptyList()
    override fun onSessionShutdown() = Unit
}

private fun SessionScriptRecord.toSessionResponse(command: String): String =
    AgentJsonProtocol.ok(
        command = command,
        payload = buildJsonObject {
            put("id", id)
            put("entryPath", entryPath)
            put("engine", engine)
            put("autoStart", autoStart)
            put("state", state)
            detail?.let { put("detail", it) }
            put("updatedAtEpochMs", updatedAtEpochMs)
        },
    )

private fun SessionPluginRecord.toSessionResponse(command: String): String =
    AgentJsonProtocol.ok(
        command = command,
        payload = buildJsonObject {
            put("id", id)
            put("type", type)
            put("enabled", enabled)
            putJsonArray("capabilityMetadata") {
                capabilityMetadata.forEach { add(JsonPrimitive(it)) }
            }
            detail?.let { put("detail", it) }
            put("updatedAtEpochMs", updatedAtEpochMs)
        },
    )

private fun JsonObject.requireString(key: String): String =
    this[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        ?: error("Missing string field: $key")

private fun JsonObject.optionalString(key: String): String? =
    this[key]?.jsonPrimitive?.content?.ifBlank { null }

private fun JsonObject.requireBoolean(key: String): Boolean =
    optionalBoolean(key) ?: error("Missing boolean field: $key")

private fun JsonObject.optionalBoolean(key: String): Boolean? =
    this[key]?.jsonPrimitive?.booleanOrNull

private fun JsonObject.optionalStringList(key: String): List<String> =
    this[key]?.jsonArray?.mapNotNull { item ->
        item.jsonPrimitive.content.ifBlank { null }
    }.orEmpty()
