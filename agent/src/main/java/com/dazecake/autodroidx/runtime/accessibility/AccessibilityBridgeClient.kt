package com.dazecake.autodroidx.runtime.accessibility

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

open class AccessibilityBridgeClient(
    private val host: String = "127.0.0.1",
    private val port: Int = AccessibilityRuntimeDefaults.BRIDGE_PORT,
    private val connectTimeoutMs: Int = 250,
    private val readTimeoutMs: Int = 1000,
) {
    open fun ping(): Boolean = runCatching {
        val response = request("ping")
        val status = response["status"]?.jsonPrimitive?.contentOrNull
        val message = response["payload"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        status == "ok" && message == "pong"
    }.getOrDefault(false)

    open fun state(): JsonObject = request("state")["payload"]?.jsonObject ?: JsonObject(emptyMap())

    open fun currentActivity(): JsonObject = request("current_activity")["payload"]?.jsonObject
        ?: JsonObject(emptyMap())

    open fun dumpUi(): JsonObject = request("dump_ui")["payload"]?.jsonObject ?: JsonObject(emptyMap())

    open fun inputTap(x: Int, y: Int): JsonObject = request(
        command = "input_tap",
        payload = buildJsonObject {
            put("x", x)
            put("y", y)
        }
    )["payload"]?.jsonObject ?: JsonObject(emptyMap())

    open fun tapUiText(text: String, index: Int): JsonObject = request(
        command = "tap_ui_text",
        payload = buildJsonObject {
            put("text", text)
            put("index", index)
        }
    )["payload"]?.jsonObject ?: JsonObject(emptyMap())

    open fun tapUiResourceId(resourceId: String, index: Int): JsonObject = request(
        command = "tap_ui_resource_id",
        payload = buildJsonObject {
            put("resourceId", resourceId)
            put("index", index)
        }
    )["payload"]?.jsonObject ?: JsonObject(emptyMap())

    protected fun request(command: String, payload: JsonObject = JsonObject(emptyMap())): JsonObject =
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            socket.soTimeout = readTimeoutMs

            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
            writer.write(AccessibilityBridgeProtocol.encodeRequest(command, payload))
            writer.newLine()
            writer.flush()

            BufferedReader(InputStreamReader(socket.getInputStream())).use { reader ->
                val response = reader.readLine() ?: error("Empty accessibility bridge response")
                AccessibilityBridgeProtocol.decodeResponse(response)
            }
        }
}
