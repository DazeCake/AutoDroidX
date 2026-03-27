package com.dazecake.autodroidx.runtime

import com.dazecake.autodroidx.utils.Log
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.InetAddress
import java.net.ServerSocket

class AgentSocketServer(
    private val port: Int,
    private val metadata: RuntimeMetadata,
) {
    fun serve() {
        val diagnostics = AgentDiagnostics(metadata, port)
        ServerSocket(port, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            Log.stage(BootstrapStage.READY, "agent socket server listening", mapOf(
                "port" to port.toString(),
            ))

            var running = true
            while (running) {
                val socket = server.accept()
                socket.use { client ->
                    val requestFrame = client.getInputStream().bufferedReader().readLine()?.trim().orEmpty()
                    val writer = client.getOutputStream().bufferedWriter()
                    val request = AgentJsonProtocol.parseRequest(requestFrame)
                    val command = request?.command

                    val response = runCatching {
                        when (command) {
                            "ping" -> AgentJsonProtocol.pong()
                            "device_info", "device-info" -> CommandResultFrame(
                                command = AgentCommand.DEVICE_INFO,
                                exitCode = AgentExitCode.OK,
                                metadata = metadata,
                                nativeSummary = null,
                            ).encode()
                            "health" -> AgentJsonProtocol.ok(
                                command = "health",
                                payload = diagnostics.healthPayload(),
                            )
                            "current_activity", "current-activity" -> AgentJsonProtocol.ok(
                                command = "current_activity",
                                payload = diagnostics.currentActivityPayload(),
                            )
                            "dump_ui" -> AgentJsonProtocol.ok(
                                command = "dump_ui",
                                payload = diagnostics.dumpUiPayload(),
                            )
                            "screenshot" -> AgentJsonProtocol.ok(
                                command = "screenshot",
                                payload = diagnostics.screenshotPayload(),
                            )
                            "launch_app" -> AgentJsonProtocol.ok(
                                command = "launch_app",
                                payload = diagnostics.launchAppPayload(request.payload),
                            )
                            "stop_app" -> AgentJsonProtocol.ok(
                                command = "stop_app",
                                payload = diagnostics.stopAppPayload(request.payload),
                            )
                            "foreground_app" -> AgentJsonProtocol.ok(
                                command = "foreground_app",
                                payload = diagnostics.foregroundAppPayload(),
                            )
                            "input_tap" -> AgentJsonProtocol.ok(
                                command = "input_tap",
                                payload = diagnostics.inputTapPayload(request.payload),
                            )
                            "input_swipe" -> AgentJsonProtocol.ok(
                                command = "input_swipe",
                                payload = diagnostics.inputSwipePayload(request.payload),
                            )
                            "input_text" -> AgentJsonProtocol.ok(
                                command = "input_text",
                                payload = diagnostics.inputTextPayload(request.payload),
                            )
                            "input_keyevent" -> AgentJsonProtocol.ok(
                                command = "input_keyevent",
                                payload = diagnostics.inputKeyeventPayload(request.payload),
                            )

                            "shutdown" -> {
                                running = false
                                AgentJsonProtocol.ok(
                                    command = "shutdown",
                                    payload = buildJsonObject { put("accepted", true) },
                                )
                            }

                            null -> AgentJsonProtocol.error(null, "invalid-request")
                            else -> AgentJsonProtocol.error(command, "unknown-command")
                        }
                    }.getOrElse { error ->
                        Log.w("Agent request failed for command=$command: ${error.message}")
                        AgentJsonProtocol.error(command, error.message ?: error::class.java.simpleName)
                    }

                    writer.write(response)
                    writer.newLine()
                    writer.flush()
                }
            }
        }
    }
}
