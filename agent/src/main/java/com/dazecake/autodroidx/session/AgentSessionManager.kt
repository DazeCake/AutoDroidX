package com.dazecake.autodroidx.session

import com.dazecake.autodroidx.runner.AgentRunner
import com.dazecake.autodroidx.runtime.AgentJsonProtocol
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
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
            null -> SessionHandleResult(response = AgentJsonProtocol.error(null, "invalid-request"))
            else -> SessionHandleResult(response = runner.run(command, payload))
        }
    }
}

data class SessionHandleResult(
    val response: String,
    val keepRunning: Boolean = true,
)

interface ScriptManager {
    fun onSessionShutdown()
}

interface PluginManager {
    fun onSessionShutdown()
}

data object NoopScriptManager : ScriptManager {
    override fun onSessionShutdown() = Unit
}

data object NoopPluginManager : PluginManager {
    override fun onSessionShutdown() = Unit
}
