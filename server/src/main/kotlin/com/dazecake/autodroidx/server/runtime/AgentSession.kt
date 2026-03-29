package com.dazecake.autodroidx.server.runtime

import com.dazecake.autodroidx.server.adb.AdbClient
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AgentSession(
    private val adbClient: AdbClient,
    private val serial: String,
) : AutoCloseable {
    private val localPort: Int = ServerSocket(0).use { it.localPort }
    private val remotePort: Int = DEFAULT_REMOTE_PORT

    fun start() {
        val artifactUpdated = adbClient.ensureAgentArtifact(serial)
        if (artifactUpdated) {
            adbClient.stopServe(serial, remotePort)
        }
        adbClient.forward(serial, localPort, remotePort)
        if (isReady()) {
            return
        }

        synchronized(lockFor(serial)) {
            if (isReady()) {
                return
            }

            adbClient.startServe(serial, remotePort)
            waitUntilReady()
        }
    }

    fun request(command: String, payload: JsonObject = JsonObject(emptyMap())): JsonObject =
        Socket("127.0.0.1", localPort).use { socket ->
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
            writer.write(JsonFrameProtocol.encodeRequest(command, payload))
            writer.newLine()
            writer.flush()

            BufferedReader(InputStreamReader(socket.getInputStream())).use { reader ->
                val response = reader.readLine() ?: error("Empty response from agent session.")
                JsonFrameProtocol.decodeResponse(response)
            }
        }

    override fun close() {
        runCatching { adbClient.removeForward(serial, localPort) }
    }

    private fun waitUntilReady() {
        repeat(20) {
            if (isReady()) {
                return
            }
            Thread.sleep(250)
        }

        val logTail = adbClient.readAgentServerLog(serial)
            .lines()
            .takeLast(20)
            .joinToString("\n")
            .ifBlank { "<empty>" }
        error("Timed out waiting for agent session to become ready. agent_log_tail:\n$logTail")
    }

    private fun isReady(): Boolean =
        runCatching { request("ping") }
            .map { response ->
                val status = response["status"]?.jsonPrimitive?.contentOrNull
                val payload = response["payload"]?.jsonObject
                val message = payload?.get("message")?.jsonPrimitive?.contentOrNull
                status == "ok" && message == "pong"
            }.getOrDefault(false)

    private companion object {
        const val DEFAULT_REMOTE_PORT: Int = 27183
        val START_LOCKS: MutableMap<String, Any> = ConcurrentHashMap()

        fun lockFor(serial: String): Any = START_LOCKS.computeIfAbsent(serial) { Any() }
    }
}
