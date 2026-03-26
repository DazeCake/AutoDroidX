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

                    val response = when (command) {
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
                        "input_tap" -> AgentJsonProtocol.ok(
                            command = "input_tap",
                            payload = diagnostics.inputTapPayload(request.payload),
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

                    writer.write(response)
                    writer.newLine()
                    writer.flush()
                }
            }
        }
    }
}
